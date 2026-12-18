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
import java.time.Duration;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import com.paylink.adapters.web.exception.ResourceNotFoundException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

class BillerAdaptersUnitTest {

    @Test
    void billerCodesAndProtocolsShouldMatchSpec() {
        ElectroCoAdapter electro = new ElectroCoAdapter(RestClient.builder(), "http://localhost:8101");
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
        ElectroCoAdapter electro = new ElectroCoAdapter(RestClient.builder(), "http://localhost:8101");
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
            ElectroCoAdapter adapter = new ElectroCoAdapter(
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

}
