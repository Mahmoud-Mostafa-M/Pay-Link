package com.paylink.adapters.biller;

import com.paylink.application.port.out.BillerGatewayPort;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * ElectroCo outbound adapter (Electricity - REST/JSON).
 * Translates between PayLink's internal domain model and ElectroCo's REST/JSON API.
 */
@Component
public class ElectroCoAdapter implements BillerGatewayPort {

    public static final String CODE = "ELECTRO";

    private final RestClient restClient;

    public ElectroCoAdapter(
            RestClient.Builder builder,
            @Value("${paylink.billers.electro.base-url:http://localhost:8101}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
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
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> response = restClient.post()
                    .uri("/electro/v1/inquiry")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "meterNumber", command.accountRef(),
                            "serviceCode", command.serviceCode()))
                    .retrieve()
                    .body(Map.class);

            if (response == null || !Boolean.TRUE.equals(response.get("found"))) {
                return new BillerInquiryResult(false, null, null, "Meter number not found");
            }
            String billNumber = String.valueOf(response.get("billNumber"));
            BigDecimal amount = new BigDecimal(String.valueOf(response.get("amount")));
            return new BillerInquiryResult(true, billNumber, amount, null);
        } catch (ResourceAccessException ex) {
            return new BillerInquiryResult(false, null, null, "ElectroCo timeout or unreachable");
        } catch (Exception ex) {
            return new BillerInquiryResult(false, null, null, "ElectroCo inquiry failed: " + ex.getMessage());
        }
    }

    @Override
    public BillerPaymentResult pay(BillerPaymentCommand command) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> response = restClient.post()
                    .uri("/electro/v1/pay")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "reference", command.paymentReference(),
                            "meterNumber", command.accountRef(),
                            "billNumber", command.billNumber() != null ? command.billNumber() : "",
                            "amount", command.amount().toPlainString()))
                    .retrieve()
                    .body(Map.class);

            if (response == null) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.UNKNOWN, null, null, "Empty response from ElectroCo");
            }
            String status = String.valueOf(response.getOrDefault("status", "UNKNOWN"));
            String billerRef = response.get("billerRef") != null ? String.valueOf(response.get("billerRef")) : null;
            if ("PAID".equalsIgnoreCase(status) || "SUCCESS".equalsIgnoreCase(status)) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.COMPLETED, billerRef, response.toString(), null);
            }
            if ("FAILED".equalsIgnoreCase(status) || "REJECTED".equalsIgnoreCase(status)) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.FAILED,
                        billerRef,
                        response.toString(),
                        String.valueOf(response.getOrDefault("reason", "Payment rejected by ElectroCo")));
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
    public BillerPaymentResult queryStatus(String paymentReference) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> response = restClient.get()
                    .uri("/electro/v1/payments/{reference}", paymentReference)
                    .retrieve()
                    .body(Map.class);
            if (response == null) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.UNKNOWN, null, null, "No response from ElectroCo status query");
            }
            String status = String.valueOf(response.getOrDefault("status", "UNKNOWN"));
            if ("PAID".equalsIgnoreCase(status) || "SUCCESS".equalsIgnoreCase(status)) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.COMPLETED,
                        String.valueOf(response.getOrDefault("billerRef", paymentReference)),
                        response.toString(),
                        null);
            }
            if ("FAILED".equalsIgnoreCase(status) || "REJECTED".equalsIgnoreCase(status)) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.FAILED, null, response.toString(), "Payment failed at ElectroCo");
            }
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.UNKNOWN, null, response.toString(), "Still pending at ElectroCo");
        } catch (Exception ex) {
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.UNKNOWN, null, null, "ElectroCo status query failed");
        }
    }
}
