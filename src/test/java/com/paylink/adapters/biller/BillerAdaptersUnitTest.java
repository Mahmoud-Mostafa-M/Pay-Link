package com.paylink.adapters.biller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.paylink.application.port.out.BillerGatewayPort.BillerInquiryCommand;
import com.paylink.application.port.out.BillerGatewayPort.BillerInquiryResult;
import com.paylink.application.port.out.BillerGatewayPort.BillerPaymentCommand;
import com.paylink.application.port.out.BillerGatewayPort.BillerPaymentResult;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class BillerAdaptersUnitTest {

    @Test
    void billerCodesAndProtocolsShouldMatchSpec() {
        ElectroCoAdapter electro = new ElectroCoAdapter(RestClient.builder(), "http://localhost:8101");
        AquaCoAdapter aquaco = new AquaCoAdapter(RestClient.builder(), "http://localhost:8102");
        TopUpNetAdapter topupnet = new TopUpNetAdapter(RestClient.builder(), "http://localhost:8103");
        NetCoAdapter netco = new NetCoAdapter();

        assertEquals("ELECTRO", electro.billerCode());
        assertEquals("REST", electro.protocol());

        assertEquals("AQUACO", aquaco.billerCode());
        assertEquals("SOAP_XML", aquaco.protocol());

        assertEquals("TOPUPNET", topupnet.billerCode());
        assertEquals("ASYNC_REST", topupnet.protocol());

        assertEquals("NETCO", netco.billerCode());
        assertEquals("BATCH_CSV", netco.protocol());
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
    void netCoShouldRejectLiveInquiryAndQueueBatchPayment() {
        NetCoAdapter netco = new NetCoAdapter();

        BillerInquiryResult inquiry = netco.inquire(
                new BillerInquiryCommand("NETCO", "INTERNET_BILL", "NET-001", null));
        assertFalse(inquiry.success());

        BillerPaymentResult payment = netco.pay(
                new BillerPaymentCommand("PL-NET-01", "NETCO", "INTERNET_BILL",
                        "NET-001", "B-1", new BigDecimal("200.00")));
        assertEquals(BillerPaymentResult.Status.PENDING_ASYNC, payment.status());
    }
}
