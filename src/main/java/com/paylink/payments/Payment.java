package com.paylink.payments;

import com.paylink.fees.Fee;

import java.math.BigDecimal;
import java.util.UUID;

public class Payment {
private final String idempotencyKey = UUID.randomUUID().toString();
private BigDecimal billAmount;
private Fee fee;
private BigDecimal total;
private PaymentState state;

Payment(BigDecimal billAmount, Fee fee, BigDecimal propertiesField, BigDecimal minPayment, BigDecimal maxPayment){
    this.billAmount = billAmount;
    state = PaymentState.INITIATED;
    this.fee = fee;
    fee.calcFee(propertiesField);
    total = billAmount.add(fee.getAmount());
    if(-1==total.compareTo(minPayment) || 1==total.compareTo(maxPayment)){
        throw new IllegalArgumentException();
    }

}

    Payment(String idempotencyKey, BigDecimal billAmount, Fee fee, BigDecimal propertiesField){
        this.billAmount = billAmount;
        state = PaymentState.INITIATED;
        this.fee = fee;
        fee.calcFee(propertiesField);
        total = billAmount.add(fee.getAmount());

    }

    public BigDecimal getTotal() {
        return total;
    }

    public String getIdempotencyKey(){return idempotencyKey;}

    public BigDecimal getBillAmount() {
        return billAmount;
    }

    public PaymentState getState() {
        return state;
    }

    public Fee getFee(){ return fee;}

    public void changeState(PaymentState state){
        this.state = this.state.transitionTo(state);
}
}
