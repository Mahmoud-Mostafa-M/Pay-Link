package com.paylink.fees;

import java.math.BigDecimal;

class FixedFee extends Fee {
    @Override
    public void calcFee(BigDecimal propertiesField){
        amount = propertiesField;
    }
}
