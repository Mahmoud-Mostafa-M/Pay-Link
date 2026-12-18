package com.paylink.fees;

import java.math.BigDecimal;

public abstract class Fee {
    void amount = new BigDecimal("0");
    public abstract BigDecimal calcFee(BigDecimal propertiesField);
    public BigDecimal getAmount(){ return amount;}
}
