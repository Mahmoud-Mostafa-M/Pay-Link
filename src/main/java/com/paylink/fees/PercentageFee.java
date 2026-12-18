package com.paylink.fees;

import java.math.BigDecimal;

class PercentageFee extends Fee {
    private BigDecimal billAmount;
    PercentageFee(BigDecimal billAmount){
        this.billAmount = billAmount;
    }
    @Override
    public BigDecimal calcFee(BigDecimal propertiesField){
        BigDecimal percentage = propertiesField.movePointLeft(2);
        amount = billAmount.multiply(percentage);
        if(0>amount.compareTo(new BigDecimal("1"))){
            amount = new BigDecimal("1");
        }
        return amount;
    }
}
