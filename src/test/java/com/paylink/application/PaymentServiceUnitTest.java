package com.paylink.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.paylink.adapters.persistence.CatalogAndFeesPersistenceAdapter;
import com.paylink.adapters.persistence.NotificationAndReconciliationPersistenceAdapter;
import com.paylink.adapters.persistence.PaymentPersistenceAdapter;
import com.paylink.adapters.persistence.WalletPersistenceAdapter;
import com.paylink.adapters.persistence.entity.BillerRecord;
import com.paylink.adapters.web.dto.CreatePaymentRequest;
import com.paylink.adapters.web.dto.PaymentInquiryRequest;
import com.paylink.adapters.web.dto.PaymentInquiryResponse;
import com.paylink.application.port.out.BillerGatewayPort;
import com.paylink.application.port.out.BillerGatewayFactory;
import com.paylink.application.port.out.BillerGatewayPort.BillerInquiryResult;
import com.paylink.application.fraud.FraudCheckChain;
import com.paylink.fees.FeeStrategyFactory;
import com.paylink.fees.FixedFeeStrategy;
import com.paylink.fees.PercentageFeeStrategy;
import com.paylink.fees.TieredFeeStrategy;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class PaymentServiceUnitTest {

    @Test
    void inquireShouldCalculateElectroCoFixedFee() {
        BillerGatewayPort electro = mock(BillerGatewayPort.class);
        when(electro.billerCode()).thenReturn("ELECTRO");
        when(electro.inquire(any())).thenReturn(
                new BillerInquiryResult(true, "BILL-101", new BigDecimal("100.00"), null));

        CatalogAndFeesPersistenceAdapter catalog = mock(CatalogAndFeesPersistenceAdapter.class);
        when(catalog.findBillerByCode("ELECTRO")).thenReturn(Optional.of(
                new BillerRecord(1L, "ELECTRO", "ElectroCo", "ELECTRICITY", "REST_JSON",
                        new BigDecimal("5.00"), new BigDecimal("10000.00"), true)));

        PaymentService service = new PaymentService(
                new BillerGatewayFactory(List.of(electro)),
                new FeeStrategyFactory(List.of(
                        new FixedFeeStrategy(), new PercentageFeeStrategy(), new TieredFeeStrategy())),
                mock(FraudCheckChain.class),
                mock(ApplicationEventPublisher.class),
                catalog,
                mock(WalletPersistenceAdapter.class),
                mock(PaymentPersistenceAdapter.class),
                mock(NotificationAndReconciliationPersistenceAdapter.class));

        PaymentInquiryResponse response = service.inquire(
                new PaymentInquiryRequest("ELECTRO", "ELECTRICITY", "MTR-999", null));

        assertEquals(true, response.success());
        assertEquals("BILL-101", response.billNumber());
        assertEquals("100.00", response.billAmount());
        assertEquals("2.50", response.feeAmount());
        assertEquals("102.50", response.totalAmount());
    }

    @Test
    void createPaymentWithoutIdempotencyKeyShouldFailFast() {
        PaymentService service = new PaymentService(
                new BillerGatewayFactory(List.of()),
                new FeeStrategyFactory(List.of(
                        new FixedFeeStrategy(), new PercentageFeeStrategy(), new TieredFeeStrategy())),
                mock(FraudCheckChain.class),
                mock(ApplicationEventPublisher.class),
                mock(CatalogAndFeesPersistenceAdapter.class),
                mock(WalletPersistenceAdapter.class),
                mock(PaymentPersistenceAdapter.class),
                mock(NotificationAndReconciliationPersistenceAdapter.class));

        CreatePaymentRequest req = new CreatePaymentRequest(
                1L, null, "ELECTRO", "ELECTRICITY", "MTR-999", "BILL-1", "100.00");

        assertThrows(IllegalArgumentException.class, () -> service.createPayment("   ", req));
    }
}
