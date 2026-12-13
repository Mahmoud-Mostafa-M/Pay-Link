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
    @ValueSource(strings = {"4","11000"})
    void PaymentShouldThrowIllegalArgumentWhenBillAmountNotInRange(BigDecimal billAmount){
        Fee fee = mock(Fee.class);
        when(fee.calcFee(new BigDecimal("2.5"))).thenReturn(new BigDecimal("2.5"));
        BigDecimal propertiesFieldForFee = new BigDecimal("2.5");
        assertThrows(IllegalArgumentException.class, () -> new Payment(billAmount,fee, propertiesFieldForFee));
    }


}
