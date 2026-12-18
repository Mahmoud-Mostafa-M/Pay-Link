package com.paylink.adapters.biller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.paylink.application.port.out.BillerGatewayPort.BillerInquiryCommand;
import com.paylink.application.port.out.BillerGatewayPort.BillerInquiryResult;
import com.paylink.application.port.out.BillerGatewayPort.BillerPaymentCommand;
import com.paylink.application.port.out.BillerGatewayPort.BillerPaymentResult;
import com.paylink.application.port.out.BillerGatewayFactory;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.io.IOException;
import java.time.Duration;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import com.paylink.adapters.web.exception.ResourceNotFoundException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.HexFormat;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

class BillerAdaptersUnitTest {

    @Test
    void billerCodesAndProtocolsShouldMatchSpec() {
        ElectroCoAdapter electro = newElectroCoAdapter(RestClient.builder(), "http://localhost:8101");
        AquaCoAdapter aquaco = new AquaCoAdapter(RestClient.builder(), "http://localhost:8102");
        TopUpNetAdapter topupnet = new TopUpNetAdapter(RestClient.builder(), "http://localhost:8103");

        assertEquals("ELECTRO", electro.billerCode());
        assertEquals("REST", electro.protocol());

        assertEquals("AQUACO", aquaco.billerCode());
        assertEquals("SOAP_XML", aquaco.protocol());

        assertEquals("TOPUPNET", topupnet.billerCode());
        assertEquals("ASYNC_REST", topupnet.protocol());
    }

    @Test
    void topUpNetInquiryShouldValidatePositiveAmount() {
        TopUpNetAdapter topupnet = new TopUpNetAdapter(RestClient.builder(), "http://localhost:8103");

        BillerInquiryResult invalid = topupnet.inquire(
                new BillerInquiryCommand("TOPUPNET", "MOBILE_TOPUP", "01012345678", BigDecimal.ZERO));
        assertFalse(invalid.success());

        BillerInquiryResult valid = topupnet.inquire(
                new BillerInquiryCommand("TOPUPNET", "MOBILE_TOPUP", "01012345678", new BigDecimal("50.00")));
        assertTrue(valid.success());
        assertEquals(new BigDecimal("50.00"), valid.billAmount());
    }

    @Test
    void billerFactoryShouldResolveRegisteredAdaptersWithoutChangingCallers() {
        ElectroCoAdapter electro = newElectroCoAdapter(RestClient.builder(), "http://localhost:8101");
        AquaCoAdapter aquaco = new AquaCoAdapter(RestClient.builder(), "http://localhost:8102");
        TopUpNetAdapter topupnet = new TopUpNetAdapter(RestClient.builder(), "http://localhost:8103");
        BillerGatewayFactory factory = new BillerGatewayFactory(java.util.List.of(electro, aquaco, topupnet));

        assertSame(electro, factory.forBiller("electro"));
        assertSame(aquaco, factory.forBiller("AQUACO"));
        assertSame(topupnet, factory.forBiller("TOPUPNET"));
        org.junit.jupiter.api.Assertions.assertThrows(
                ResourceNotFoundException.class, () -> factory.forBiller("NEW_BILLER"));
    }

    @Test
    void electroCoResponseBeyondConfiguredTimeoutShouldBecomeUnknown() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/electro/v1/pay", exchange -> {
            try {
                Thread.sleep(300);
                byte[] response = "{\"status\":\"PAID\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        try {
            SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
            requestFactory.setConnectTimeout(Duration.ofSeconds(1));
            requestFactory.setReadTimeout(Duration.ofMillis(50));
            ElectroCoAdapter adapter = newElectroCoAdapter(
                    RestClient.builder().requestFactory(requestFactory),
                    "http://127.0.0.1:" + server.getAddress().getPort());

            BillerPaymentResult result = adapter.pay(new BillerPaymentCommand(
                    "PL-TIMEOUT", "ELECTRO", "ELECTRICITY", "METER-1", "BILL-1", new BigDecimal("100.00")));

            assertEquals(BillerPaymentResult.Status.UNKNOWN, result.status());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void aquaCoRefusalCodeShouldBecomeFailedWithClearReason() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/aquaco/soap", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] response = ("<Envelope><Status>ERROR</Status><ErrorMessage>"
                    + "AQUA-42: overpayment refused</ErrorMessage></Envelope>")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/xml");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            AquaCoAdapter adapter = new AquaCoAdapter(
                    RestClient.builder(), "http://127.0.0.1:" + server.getAddress().getPort());

            BillerPaymentResult result = adapter.pay(new BillerPaymentCommand(
                    "PL-AQUA-FAIL", "AQUACO", "WATER", "ACCOUNT-1", "BILL-1", new BigDecimal("100.00")));

            assertEquals(BillerPaymentResult.Status.FAILED, result.status());
            assertEquals("AQUA-42: overpayment refused", result.errorMessage());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void electroCoV2RequestsShouldBeSignedAndTranslateAmountsToPiasters() throws Exception {
        String secret = "test-electro-secret";
        String keyId = "test-key";
        ObjectMapper mapper = new ObjectMapper();
        AtomicReference<Map<String, Object>> inquiryBody = new AtomicReference<>();
        AtomicReference<Map<String, Object>> paymentBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/electro/v2/inquiries", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            boolean valid = isValidElectroSignature(exchange, secret, body);
            inquiryBody.set(mapper.readValue(body,
                    new tools.jackson.core.type.TypeReference<>() { }));
            sendJson(exchange, valid ? 200 : 401,
                    "{\"accountFound\":true,\"invoiceId\":\"EL-42\",\"amountPiasters\":12550}");
        });
        server.createContext("/electro/v2/payments", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            boolean valid = isValidElectroSignature(exchange, secret, body);
            paymentBody.set(mapper.readValue(body,
                    new tools.jackson.core.type.TypeReference<>() { }));
            sendJson(exchange, valid ? 200 : 401,
                    "{\"paymentStatus\":\"PAID\",\"electroReference\":\"EC-42\"}");
        });
        server.createContext("/electro/v2/payments/PL-SIGNED", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            boolean valid = isValidElectroSignature(exchange, secret, body);
            sendJson(exchange, valid ? 200 : 401,
                    "{\"paymentStatus\":\"PAID\",\"electroReference\":\"EC-42\"}");
        });
        server.start();
        try {
            ElectroCoAdapter adapter = new ElectroCoAdapter(
                    RestClient.builder(), mapper, "http://127.0.0.1:" + server.getAddress().getPort(), keyId, secret);

            BillerInquiryResult inquiry = adapter.inquire(
                    new BillerInquiryCommand("ELECTRO", "ELECTRICITY", "MTR-42", null));
            assertTrue(inquiry.success());
            assertEquals("EL-42", inquiry.billNumber());
            assertEquals(new BigDecimal("125.50"), inquiry.billAmount());
            assertEquals("MTR-42", inquiryBody.get().get("customerAccount"));
            assertEquals("ELECTRICITY", inquiryBody.get().get("serviceId"));

            BillerPaymentResult payment = adapter.pay(new BillerPaymentCommand(
                    "PL-SIGNED", "ELECTRO", "ELECTRICITY", "MTR-42", "EL-42", new BigDecimal("125.50")));
            assertEquals(BillerPaymentResult.Status.COMPLETED, payment.status());
            assertEquals(12550, ((Number) paymentBody.get().get("amountPiasters")).longValue());
            assertEquals("PL-SIGNED", paymentBody.get().get("clientReference"));

            BillerPaymentResult status = adapter.queryStatus("PL-SIGNED");
            assertEquals(BillerPaymentResult.Status.COMPLETED, status.status());
        } finally {
            server.stop(0);
        }
    }

        private boolean isValidElectroSignature(
                com.sun.net.httpserver.HttpExchange exchange, String secret, String body) {
        String keyId = exchange.getRequestHeaders().getFirst("X-Electro-Key-Id");
        String timestamp = exchange.getRequestHeaders().getFirst("X-Electro-Timestamp");
        String signature = exchange.getRequestHeaders().getFirst("X-Electro-Signature");
        if (!"test-key".equals(keyId) || timestamp == null || signature == null) {
            return false;
        }
        String canonical = exchange.getRequestMethod() + "\n" + exchange.getRequestURI().getPath()
                + "\n" + timestamp + "\n" + body;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String expected = HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
            return MessageDigest.isEqual(
                    expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("Could not validate test ElectroCo signature", ex);
        }
    }

    private void sendJson(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws IOException {
        byte[] response = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, response.length);
        exchange.getResponseBody().write(response);
        exchange.close();
    }

    private ElectroCoAdapter newElectroCoAdapter(RestClient.Builder builder, String baseUrl) {
        return new ElectroCoAdapter(builder, new ObjectMapper(), baseUrl, "local-electro-key", "local-only-electro-secret");
    }
}
