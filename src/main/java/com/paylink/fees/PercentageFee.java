package com.paylink.fees;

import java.math.BigDecimal;

class PercentageFee extends Fee {
    private BigDecimal billAmount;
    PercentageFee(BigDecimal billAmount){
        this.billAmount = billAmount;
    }
    @Override
    public void calcFee(BigDecimal propertiesField){
        propertiesField.movePointLeft(2);
        amount = billAmount.multiply(propertiesField);
    }
}
