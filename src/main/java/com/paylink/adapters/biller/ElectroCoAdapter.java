package com.paylink.adapters.biller;

import tools.jackson.databind.ObjectMapper;
import com.paylink.application.port.out.BillerGatewayPort;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * ElectroCo outbound adapter (Electricity - signed REST/JSON API v2).
 * Keeps ElectroCo's field names, currency units, and request signing isolated here.
 */
@Component
public class ElectroCoAdapter implements BillerGatewayPort {

    public static final String CODE = "ELECTRO";
    private static final String SIGNATURE_ALGORITHM = "HmacSHA256";
    private static final String SIGNATURE_HEADER = "X-Electro-Signature";
    private static final String KEY_ID_HEADER = "X-Electro-Key-Id";
    private static final String TIMESTAMP_HEADER = "X-Electro-Timestamp";
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String keyId;
    private final String signingSecret;

    public ElectroCoAdapter(
            RestClient.Builder builder,
            ObjectMapper objectMapper,
            @Value("${paylink.billers.electro.base-url:http://localhost:8101}") String baseUrl,
            @Value("${paylink.billers.electro.signing-key-id:local-electro-key}") String keyId,
            @Value("${paylink.billers.electro.signing-secret:local-only-electro-secret}") String signingSecret) {
        this.restClient = builder.baseUrl(baseUrl).build();
        this.objectMapper = objectMapper;
        this.keyId = keyId;
        this.signingSecret = signingSecret;
    }

    @Override
    public String billerCode() {
        return CODE;
    }

    @Override
    public String protocol() {
        return "REST";
    }

    @Override
    public BillerInquiryResult inquire(BillerInquiryCommand command) {
        Map<String, Object> request = Map.of(
                "serviceId", command.serviceCode(),
                "customerAccount", command.accountRef());
        try {
            Map<String, Object> response = post("/electro/v2/inquiries", request);
            if (response == null || !Boolean.TRUE.equals(response.get("accountFound"))) {
                return new BillerInquiryResult(false, null, null, "Meter number not found");
            }
            String billNumber = String.valueOf(response.get("invoiceId"));
            BigDecimal amount = fromPiasters(response.get("amountPiasters"));
            return new BillerInquiryResult(true, billNumber, amount, null);
        } catch (ResourceAccessException ex) {
            return new BillerInquiryResult(false, null, null, "ElectroCo timeout or unreachable");
        } catch (Exception ex) {
            return new BillerInquiryResult(false, null, null, "ElectroCo inquiry failed: " + ex.getMessage());
        }
    }

    @Override
    public BillerPaymentResult pay(BillerPaymentCommand command) {
        Map<String, Object> request = Map.of(
                "clientReference", command.paymentReference(),
                "customerAccount", command.accountRef(),
                "invoiceId", command.billNumber() != null ? command.billNumber() : "",
                "amountPiasters", toPiasters(command.amount()));
        try {
            Map<String, Object> response = post("/electro/v2/payments", request);
            if (response == null) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.UNKNOWN, null, null, "Empty response from ElectroCo");
            }
            String status = String.valueOf(response.getOrDefault("paymentStatus", "UNKNOWN"));
            String billerRef = stringValue(response.get("electroReference"));
            if ("PAID".equalsIgnoreCase(status) || "SUCCESS".equalsIgnoreCase(status)) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.COMPLETED, billerRef, response.toString(), null);
            }
            if ("FAILED".equalsIgnoreCase(status) || "REJECTED".equalsIgnoreCase(status)) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.FAILED,
                        billerRef,
                        response.toString(),
                        String.valueOf(response.getOrDefault("rejectionReason", "Payment rejected by ElectroCo")));
            }
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.UNKNOWN, billerRef, response.toString(), "Unrecognized status");
        } catch (ResourceAccessException ex) {
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.UNKNOWN, null, null, "ElectroCo timeout after 10s");
        } catch (RestClientException ex) {
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.UNKNOWN, null, null, "ElectroCo response unavailable");
        } catch (Exception ex) {
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.FAILED, null, null, "ElectroCo error: " + ex.getMessage());
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public BillerPaymentResult queryStatus(String paymentReference) {
        String path = "/electro/v2/payments/" + paymentReference;
        try {
            Map<String, Object> response = restClient.get()
                    .uri("/electro/v2/payments/{reference}", paymentReference)
                    .headers(headers -> addSignature(headers, "GET", path, ""))
                    .retrieve()
                    .body(Map.class);
            if (response == null) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.UNKNOWN, null, null, "No response from ElectroCo status query");
            }
            String status = String.valueOf(response.getOrDefault("paymentStatus", "UNKNOWN"));
            String billerRef = stringValue(response.get("electroReference"));
            if ("PAID".equalsIgnoreCase(status) || "SUCCESS".equalsIgnoreCase(status)) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.COMPLETED,
                        billerRef != null ? billerRef : paymentReference,
                        response.toString(),
                        null);
            }
            if ("FAILED".equalsIgnoreCase(status) || "REJECTED".equalsIgnoreCase(status)) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.FAILED,
                        billerRef,
                        response.toString(),
                        "Payment failed at ElectroCo");
            }
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.UNKNOWN, billerRef, response.toString(), "Still pending at ElectroCo");
        } catch (Exception ex) {
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.UNKNOWN, null, null, "ElectroCo status query failed");
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> post(String path, Map<String, Object> body) {
        String json = writeJson(body);
        return restClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .headers(headers -> addSignature(headers, "POST", path, json))
                .body(json)
                .retrieve()
                .body(Map.class);
    }

    private void addSignature(HttpHeaders headers, String method, String path, String body) {
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        String canonical = method + "\n" + path + "\n" + timestamp + "\n" + body;
        headers.set(KEY_ID_HEADER, keyId);
        headers.set(TIMESTAMP_HEADER, timestamp);
        headers.set(SIGNATURE_HEADER, hmac(canonical));
    }

    private String writeJson(Map<String, Object> body) {
        try {
            return objectMapper.writeValueAsString(body);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not serialize ElectroCo request", ex);
        }
    }

    private String hmac(String canonical) {
        try {
            Mac mac = Mac.getInstance(SIGNATURE_ALGORITHM);
            mac.init(new SecretKeySpec(signingSecret.getBytes(StandardCharsets.UTF_8), SIGNATURE_ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException("Could not sign ElectroCo request", ex);
        }
    }

    private long toPiasters(BigDecimal pounds) {
        return pounds.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
    }

    private BigDecimal fromPiasters(Object piasters) {
        return new BigDecimal(String.valueOf(piasters)).movePointLeft(2);
    }

    private String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
