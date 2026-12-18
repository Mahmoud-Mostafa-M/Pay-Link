package com.paylink.payments;

import com.paylink.fees.Fee;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class PaymentTest {
    @ParameterizedTest
    @ValueSource(strings = {"1","11000"})
    void PaymentShouldThrowIllegalArgumentWhenPaymentTotalNotInRange(BigDecimal billAmount){
        Fee fee = mock(Fee.class);
        when(fee.getAmount()).thenReturn(new BigDecimal("2.5"));
        BigDecimal propertiesFieldForFee = new BigDecimal("2.5");
        BigDecimal minPayment = new BigDecimal("5");
        BigDecimal maxPayment = new BigDecimal("10000");
        assertThrows(IllegalArgumentException.class, () -> new Payment(billAmount,fee, propertiesFieldForFee, minPayment, maxPayment));
    }


}
