package com.paylink.adapters.biller;

import com.paylink.application.port.out.BillerGatewayPort;
import java.math.BigDecimal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * AquaCo outbound adapter (Water - SOAP-style XML over HTTP).
 * Translates between PayLink's internal domain model and AquaCo's XML envelopes.
 */
@Component
public class AquaCoAdapter implements BillerGatewayPort {

    public static final String CODE = "AQUACO";

    private final RestClient restClient;

    public AquaCoAdapter(
            RestClient.Builder builder,
            @Value("${paylink.billers.aquaco.base-url:http://localhost:8102}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    @Override
    public String billerCode() {
        return CODE;
    }

    @Override
    public String protocol() {
        return "SOAP_XML";
    }

    @Override
    public BillerInquiryResult inquire(BillerInquiryCommand command) {
        String xmlRequest = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body>
                    <InquiryRequest>
                      <AccountNumber>%s</AccountNumber>
                      <ServiceCode>%s</ServiceCode>
                    </InquiryRequest>
                  </soap:Body>
                </soap:Envelope>
                """.formatted(escapeXml(command.accountRef()), escapeXml(command.serviceCode()));
        try {
            String xmlResponse = restClient.post()
                    .uri("/aquaco/soap")
                    .contentType(MediaType.APPLICATION_XML)
                    .body(xmlRequest)
                    .retrieve()
                    .body(String.class);

            if (xmlResponse == null || !xmlResponse.contains("<Status>OK</Status>")) {
                return new BillerInquiryResult(false, null, null, extractTag(xmlResponse, "ErrorMessage"));
            }
            String billNumber = extractTag(xmlResponse, "BillNumber");
            BigDecimal amount = new BigDecimal(extractTag(xmlResponse, "Amount"));
            return new BillerInquiryResult(true, billNumber, amount, null);
        } catch (ResourceAccessException ex) {
            return new BillerInquiryResult(false, null, null, "AquaCo SOAP timeout or unreachable");
        } catch (Exception ex) {
            return new BillerInquiryResult(false, null, null, "AquaCo inquiry failed: " + ex.getMessage());
        }
    }

    @Override
    public BillerPaymentResult pay(BillerPaymentCommand command) {
        String xmlRequest = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body>
                    <PaymentRequest>
                      <Reference>%s</Reference>
                      <AccountNumber>%s</AccountNumber>
                      <BillNumber>%s</BillNumber>
                      <Amount>%s</Amount>
                    </PaymentRequest>
                  </soap:Body>
                </soap:Envelope>
                """.formatted(
                escapeXml(command.paymentReference()),
                escapeXml(command.accountRef()),
                escapeXml(command.billNumber() != null ? command.billNumber() : ""),
                command.amount().toPlainString());
        try {
            String xmlResponse = restClient.post()
                    .uri("/aquaco/soap")
                    .contentType(MediaType.APPLICATION_XML)
                    .body(xmlRequest)
                    .retrieve()
                    .body(String.class);

            if (xmlResponse == null) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.UNKNOWN, null, null, "Empty XML response from AquaCo");
            }
            String status = extractTag(xmlResponse, "Status");
            String billerRef = extractTag(xmlResponse, "BillerRef");
            if ("PAID".equalsIgnoreCase(status) || "OK".equalsIgnoreCase(status)) {
                return new BillerPaymentResult(BillerPaymentResult.Status.COMPLETED, billerRef, xmlResponse, null);
            }
            if ("FAILED".equalsIgnoreCase(status) || "ERROR".equalsIgnoreCase(status)) {
                String error = extractTag(xmlResponse, "ErrorMessage");
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.FAILED,
                        billerRef,
                        xmlResponse,
                        error != null ? error : "Rejected by AquaCo");
            }
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.UNKNOWN, billerRef, xmlResponse, "Unrecognized AquaCo XML status");
        } catch (ResourceAccessException ex) {
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.UNKNOWN, null, null, "AquaCo timeout after 10s");
        } catch (Exception ex) {
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.FAILED, null, null, "AquaCo error: " + ex.getMessage());
        }
    }

    @Override
    public BillerPaymentResult queryStatus(String paymentReference) {
        String xmlRequest = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body>
                    <StatusQueryRequest>
                      <Reference>%s</Reference>
                    </StatusQueryRequest>
                  </soap:Body>
                </soap:Envelope>
                """.formatted(escapeXml(paymentReference));
        try {
            String xmlResponse = restClient.post()
                    .uri("/aquaco/soap")
                    .contentType(MediaType.APPLICATION_XML)
                    .body(xmlRequest)
                    .retrieve()
                    .body(String.class);
            String status = extractTag(xmlResponse, "Status");
            if ("PAID".equalsIgnoreCase(status) || "OK".equalsIgnoreCase(status)) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.COMPLETED, paymentReference, xmlResponse, null);
            }
            if ("FAILED".equalsIgnoreCase(status) || "ERROR".equalsIgnoreCase(status)) {
                return new BillerPaymentResult(
                        BillerPaymentResult.Status.FAILED, null, xmlResponse, "Payment failed at AquaCo");
            }
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.UNKNOWN, null, xmlResponse, "Still pending at AquaCo");
        } catch (Exception ex) {
            return new BillerPaymentResult(
                    BillerPaymentResult.Status.UNKNOWN, null, null, "AquaCo status query failed");
        }
    }

    private String extractTag(String xml, String tag) {
        if (xml == null) {
            return null;
        }
        String open = "<" + tag + ">";
        String close = "</" + tag + ">";
        int start = xml.indexOf(open);
        int end = xml.indexOf(close);
        if (start < 0 || end < 0 || end <= start) {
            return null;
        }
        return xml.substring(start + open.length(), end).trim();
    }

    private String escapeXml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
