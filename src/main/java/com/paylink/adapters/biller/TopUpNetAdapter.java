package com.paylink.adapters.biller;

import com.paylink.application.port.out.BillerGatewayPort;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * TopUpNet outbound adapter (Mobile Top-Up - Asynchronous REST/JSON).
 * Payments return PENDING_ASYNC immediately; final result arrives via POST /api/callbacks/topupnet.
 */
@Component
public class TopUpNetAdapter implements BillerGatewayPort {

    public static final String CODE = "TOPUPNET";

    private final RestClient restClient;

    public TopUpNetAdapter(
            RestClient.Builder builder,
            @Value("${paylink.billers.topupnet.base-url:http://localhost:8103}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    @Override
    public String billerCode() {
        return CODE;
    }

    @Override
    public String protocol() {
        return "ASYNC_REST";
    }

    @Override
    public BillerInquiryResult inquire(BillerInquiryCommand command) {
        if (command.amount() == null || command.amount().compareTo(BigDecimal.ZERO) <= 0) {
            return new BillerInquiryResult(false, null, null, "TopUpNet requires a positive amount");
        }
        return new BillerInquiryResult(true, "TOPUP-" + command.accountRef(), command.amount(), null);
    }

    @Override public BillerPaymentResult pay(BillerPaymentCommand command) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> response = restClient.post()
                    .uri("/topupnet/v1/topups")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "reference", command.paymentReference(),
                            "phoneNumber", command.accountRef(),
                            "amount", command.amount().toPlainString(),
                            "callbackUrl", "/api/callbacks/topupnet"))
                    .retrieve()
                    .body(Map.class);

            if (response == null) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.UNKNOWN, null, null, "Empty response from TopUpNet");
            }
            String billerRef = response.get("billerRef") != null ? String.valueOf(response.get("billerRef")) : null;
            return new BillerPaymentResult(
					BillerPaymentResult.Status.PENDING_ASYNC, billerRef, response.toString(), null);
        } catch (ResourceAccessException ex) {
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.UNKNOWN, null, null, "TopUpNet timeout after 10s");
        } catch (Exception ex) {
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.FAILED, null, null, "TopUpNet error: " + ex.getMessage());
        }
    }

    @Override
    public BillerPaymentResult queryStatus(String paymentReference) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> response = restClient.get()
                    .uri("/topupnet/v1/topups/{reference}", paymentReference)
                    .retrieve()
                    .body(Map.class);
            if (response == null) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.UNKNOWN, null, null, "No response from TopUpNet status query");
            }
            String status = String.valueOf(response.getOrDefault("status", "PENDING"));
            if ("success".equalsIgnoreCase(status)) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.COMPLETED, paymentReference, response.toString(), null);
            }
            if ("failed".equalsIgnoreCase(status)) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.FAILED, null, response.toString(), "TopUpNet top-up failed");
            }
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.PENDING_ASYNC, null, response.toString(), "Awaiting callback");
        } catch (Exception ex) {
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.UNKNOWN, null, null, "TopUpNet status query failed");
        }
    }
}
