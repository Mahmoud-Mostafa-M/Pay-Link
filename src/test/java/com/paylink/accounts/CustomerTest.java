package com.paylink.accounts;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.math.BigDecimal;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

class CustomerTest {

    private static final LocalDate TODAY =  LocalDate.now();
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);

    private static final BigDecimal DAILY_LIMIT = new BigDecimal("5000.00");
    private static final BigDecimal VERIFIED_DAILY_LIMIT = new BigDecimal("30000.00");
    private static final Properties PROPERTIES = new Properties(
            DAILY_LIMIT, VERIFIED_DAILY_LIMIT);

    @Test
    void UpdateRemainingDailyLimitShouldSubtractPaymentTotalWhenOnSameDayAsLastUpdated() {
        Customer customer = new Customer(
                "testUser",
                "hashed-secret",
                PROPERTIES
        );
        BigDecimal paymentTotal = new BigDecimal("1200.00");

            customer.updateRemainingDailyLimit(paymentTotal);

        assertEquals(new BigDecimal("3800.00"), customer.getRemainingDailyLimit());
        assertEquals(TODAY, customer.getDailyLimitLastReset());
    }

    @Test
    void UpdateRemainingDailyLimitShouldResetToDailyLimitAndUpdateDateBeforeSubtractingWhenDayAdvances() {
        try (MockedStatic<LocalDate> mockedLocalDate = mockStatic(LocalDate.class)) {
            mockedLocalDate.when(LocalDate::now).thenReturn(YESTERDAY);
            Customer customer = new Customer(
                    "testUser",
                    "hashed-secret",
                    PROPERTIES
            );
            mockedLocalDate.when(LocalDate::now).thenReturn(TODAY);
            BigDecimal paymentTotal = new BigDecimal("1500.00");
            customer.updateRemainingDailyLimit(paymentTotal);

            assertEquals(new BigDecimal("3500.00"), customer.getRemainingDailyLimit());
            assertEquals(TODAY, customer.getDailyLimitLastReset());
        }
    }

    @Test
    void UpdateRemainingDailyLimitShouldAllowRemainingDailyLimitToReachZeroOnExactPayment() {
        Customer customer = new Customer(
                "testUser",
                "hashed-secret",
                PROPERTIES
        );
        BigDecimal paymentTotal = new BigDecimal("5000.00");
        customer.updateRemainingDailyLimit(paymentTotal);

        assertEquals(0, BigDecimal.ZERO.compareTo(customer.getRemainingDailyLimit()));
        assertEquals(TODAY, customer.getDailyLimitLastReset());
    }

    @Test
    void UpdateRemainingDailyLimitShouldThrowIllegalArgumentExceptionWhenPaymentExceedsRemainingLimitWhenUnverified() {
        Customer customer = new Customer(
                "testUser",
                "hashed-secret",
                PROPERTIES
        );
        BigDecimal paymentTotal = new BigDecimal("5000.01");

        assertThrows(
                IllegalArgumentException.class,
                () -> customer.updateRemainingDailyLimit(paymentTotal)
        );
        assertEquals(new BigDecimal("5000.00"), customer.getRemainingDailyLimit());
        assertEquals(TODAY, customer.getDailyLimitLastReset());
    }

    @Test
    void UpdateRemainingDailyLimitShouldSubtractPaymentTotalWhenVerifiedOnSameDayAsLastUpdated() {
        Customer customer = new Customer(
                "testUser",
                "hashed-secret",
                PROPERTIES
        );
        customer.upgrade();
        BigDecimal paymentTotal = new BigDecimal("4500.00");

        customer.updateRemainingDailyLimit(paymentTotal);

        assertEquals(new BigDecimal("25500.00"), customer.getRemainingDailyLimit());
        assertEquals(TODAY, customer.getDailyLimitLastReset());
    }

    @Test
    void UpdateRemainingDailyLimitShouldResetToVerifiedLimitAndUpdateDateBeforeSubtractingWhenDayAdvances() {
        try (MockedStatic<LocalDate> mockedLocalDate = mockStatic(LocalDate.class)) {
            mockedLocalDate.when(LocalDate::now).thenReturn(YESTERDAY);
            Customer customer = new Customer(
                    "testUser",
                    "hashed-secret",
                    PROPERTIES
            );
            customer.upgrade();
            BigDecimal paymentTotal = new BigDecimal("7000.00");
            mockedLocalDate.when(LocalDate::now).thenReturn(TODAY);
            customer.updateRemainingDailyLimit(paymentTotal);

            assertEquals(new BigDecimal("23000.00"), customer.getRemainingDailyLimit());
            assertEquals(TODAY, customer.getDailyLimitLastReset());

        }
    }

    @Test
    void UpdateRemainingDailyLimitShouldAllowRemainingDailyLimitToReachZeroOnExactPaymentWhenVerified() {
        Customer customer = new Customer(
                "testUser",
                "hashed-secret",
                PROPERTIES
        );
        customer.upgrade();
        BigDecimal paymentTotal = new BigDecimal("30000.00");

        customer.updateRemainingDailyLimit(paymentTotal);

        assertEquals(0, BigDecimal.ZERO.compareTo(customer.getRemainingDailyLimit()));
        assertEquals(TODAY, customer.getDailyLimitLastReset());
    }

    @Test
    void UpdateRemainingDailyLimitShouldThrowIllegalArgumentExceptionWhenPaymentExceedsRemainingLimitWhenVerified() {
        Customer customer = new Customer(
                "testUser",
                "hashed-secret",
                PROPERTIES
        );
        customer.upgrade();
        BigDecimal paymentTotal = new BigDecimal("30000.01");

        assertThrows(
                IllegalArgumentException.class,
                () -> customer.updateRemainingDailyLimit(paymentTotal)
        );
        assertEquals(new BigDecimal("30000.00"), customer.getRemainingDailyLimit());
        assertEquals(TODAY, customer.getDailyLimitLastReset());
    }

}
