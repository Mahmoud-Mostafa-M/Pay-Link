package com.paylink.fees;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class FeeTest {
    static LocalDate promotionStart = LocalDate.of(2026, 12, 21);
    static LocalDate promotionEnd = LocalDate.of(2026, 12, 27);
   static Properties properties = new Properties(new BigDecimal("2.5"), new BigDecimal("2.5"),
            new BigDecimal("1"), new BigDecimal("1.5"),
            new BigDecimal("2"), new BigDecimal("4"), new BigDecimal("200"),
            new BigDecimal("0"),
            promotionStart, promotionEnd, "biller1");
    @Test
    void PercentageFeeShouldBePercentageOfBillAmount(){
        BigDecimal billAmount = new BigDecimal("300");
        Fee percentageFee = new PercentageFee(billAmount);
        percentageFee.calcFee(properties.mobilePercentage());
        assertEquals(0, new BigDecimal("4.5").compareTo(percentageFee.getAmount()));

    }

    @Test
    void PercentageFeeShouldBeMinimumWhenFeeLessThanMinimum(){
        BigDecimal billAmount = new BigDecimal("50");
        Fee percentageFee = new PercentageFee(billAmount);
        percentageFee.calcFee(properties.mobilePercentage());
        assertEquals(new BigDecimal("1"), percentageFee.getAmount());
    }
static List<BigDecimal> fixedFeeAmounts(){
        return List.of(properties.electricity(), properties.internetTier1());
}
    @ParameterizedTest
    @MethodSource("fixedFeeAmounts")
    void FixedAmountFeeShouldBeAmountPassed(BigDecimal fixedAmount){
        Fee fixedFee = new FixedFee();
        fixedFee.calcFee(fixedAmount);
        assertEquals(fixedAmount, fixedFee.getAmount());
    }
}
