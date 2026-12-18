package com.paylink.accounts;

import java.math.BigDecimal;
import java.time.LocalDate;

public class Customer extends User {
    private boolean isVerified;
    private boolean verifiedLimitApplied;
    private final Properties properties;
    public Wallet wallet;
    private BigDecimal remainingDailyLimit;
    private LocalDate dailyLimitLastReset;
    public Customer(String username, String password, Properties properties){
        super(username, password, Role.CUSTOMER);
        isVerified = false;
        verifiedLimitApplied=false;
        this.properties = properties;
        wallet = new Wallet();
        remainingDailyLimit = properties.dailyLimit();
        dailyLimitLastReset = LocalDate.now();
    }
    public void upgrade(){isVerified=true;}
    public BigDecimal getRemainingDailyLimit(){return remainingDailyLimit;}
    public LocalDate getDailyLimitLastReset(){return dailyLimitLastReset;}
    public void updateRemainingDailyLimit(BigDecimal paymentTotal){
        if(dailyLimitLastReset.isBefore(LocalDate.now())){
            if(isVerified){
                remainingDailyLimit = properties.verifiedDailyLimit();
                verifiedLimitApplied=true;
            }
           else {remainingDailyLimit = properties.dailyLimit();}
            dailyLimitLastReset = LocalDate.now();
        }
        else if (isVerified && !verifiedLimitApplied) {
            BigDecimal limitIncrease = properties.verifiedDailyLimit().subtract(properties.dailyLimit());
            remainingDailyLimit = remainingDailyLimit.add(limitIncrease);
            verifiedLimitApplied = true;
        }
        if (paymentTotal.compareTo(remainingDailyLimit) > 0) {
            throw new IllegalArgumentException("Payment total exceeds remaining daily limit");
        }
        remainingDailyLimit = remainingDailyLimit.subtract(paymentTotal);
    }
}
