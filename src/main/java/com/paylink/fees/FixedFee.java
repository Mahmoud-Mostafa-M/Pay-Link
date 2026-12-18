package com.paylink.fees;

import java.math.BigDecimal;

class FixedFee extends Fee {
    @Override
    public BigDecimal calcFee(BigDecimal propertiesField){
        return amount = propertiesField;
    }
}
