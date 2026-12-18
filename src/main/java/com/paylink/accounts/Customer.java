package com.paylink.accounts;

import java.math.BigDecimal;
import java.time.LocalDate;

public class Customer extends User {
    private boolean isVerified;
    private final Properties properties;
    public Wallet wallet;
    private BigDecimal remainingDailyLimit;
    private LocalDate dailyLimitLastReset;
    public Customer(String username, String password, Properties properties){
        super(username, password, Role.CUSTOMER);
        isVerified = false;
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
            }
           else remainingDailyLimit = properties.dailyLimit();
            dailyLimitLastReset = LocalDate.now();
        }
        if(0<paymentTotal.compareTo(remainingDailyLimit)){
            throw new IllegalArgumentException();
        }
        remainingDailyLimit = remainingDailyLimit.subtract(paymentTotal);
    }
}
