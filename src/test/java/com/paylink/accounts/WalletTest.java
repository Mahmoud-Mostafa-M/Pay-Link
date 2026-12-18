package com.paylink.accounts;

import com.paylink.accounts.LedgerEntry.BalanceBucket;
import com.paylink.accounts.LedgerEntry.EntryType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WalletTest {

    private Wallet wallet;

    @BeforeEach
    void setUp() {
        wallet = new Wallet();
    }

    @Test
    void GetLedgersShouldBeUnmodifiable() {
        wallet.topUp(new BigDecimal("100.00"));
        List<LedgerEntry> view = wallet.getLedgers();

        assertThrows(
                UnsupportedOperationException.class,
                () -> view.add(new LedgerEntry(EntryType.TOP_UP, BalanceBucket.AVAILABLE, BigDecimal.TEN))
        );
    }

    @Test
    void TopUpShouldAppendAvailableEntryAndUpdateAvailableBalance() {
        wallet.topUp(new BigDecimal("250.00"));
        wallet.topUp(new BigDecimal("50.00"));

        assertEquals(0, new BigDecimal("300.00").compareTo(wallet.getAvailableBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(wallet.getHeldBalance()));
        assertEquals(2, wallet.getLedgers().size());
        assertEquals(EntryType.TOP_UP, wallet.getLedgers().get(0).getType());
        assertEquals(BalanceBucket.AVAILABLE, wallet.getLedgers().get(0).getBucket());
        assertEquals(0, new BigDecimal("250.00").compareTo(wallet.getLedgers().get(0).getAmount()));
    }

    @Test
    void TopUpShouldRejectNonPositiveOrNullAmount() {
        assertThrows(IllegalArgumentException.class, () -> wallet.topUp(BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> wallet.topUp(new BigDecimal("-10.00")));
        assertThrows(IllegalArgumentException.class, () -> wallet.topUp(null));
    }

    @Test
    void HoldPaymentShouldSucceedsWhenAvailableBalanceCoversAmount() {
        wallet.topUp(new BigDecimal("200.00"));

        boolean held = wallet.holdPayment(new BigDecimal("75.00"));

        assertTrue(held);
        assertEquals(0, new BigDecimal("125.00").compareTo(wallet.getAvailableBalance()));
        assertEquals(0, new BigDecimal("75.00").compareTo(wallet.getHeldBalance()));
        assertEquals(3, wallet.getLedgers().size());
        assertEquals(0, new BigDecimal("-75.00").compareTo(wallet.getLedgers().get(1).getAmount()));
        assertEquals(BalanceBucket.AVAILABLE, wallet.getLedgers().get(1).getBucket());
        assertEquals(0, new BigDecimal("75.00").compareTo(wallet.getLedgers().get(2).getAmount()));
        assertEquals(BalanceBucket.HELD, wallet.getLedgers().get(2).getBucket());
    }

    @Test
    void HoldPaymentShouldSucceedWhenAmountEqualsAvailableBalanceExactly() {
        wallet.topUp(new BigDecimal("100.00"));

        assertTrue(wallet.holdPayment(new BigDecimal("100.00")));
        assertEquals(0, BigDecimal.ZERO.compareTo(wallet.getAvailableBalance()));
        assertEquals(0, new BigDecimal("100.00").compareTo(wallet.getHeldBalance()));
    }

    @Test
    void HoldPaymentShouldReturnFalseWithoutAddingHoldEntriesWhenInsufficientFunds() {
        wallet.topUp(new BigDecimal("40.00"));

        boolean held = wallet.holdPayment(new BigDecimal("40.01"));

        assertFalse(held);
        assertEquals(0, new BigDecimal("40.00").compareTo(wallet.getAvailableBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(wallet.getHeldBalance()));
        assertEquals(1, wallet.getLedgers().size());
    }
    @Test
    void HoldPaymentShouldRejectNonPositiveOrNullAmount() {
        wallet.topUp(new BigDecimal("100.00"));

        assertThrows(IllegalArgumentException.class, () -> wallet.holdPayment(BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> wallet.holdPayment(new BigDecimal("-5.00")));
        assertThrows(IllegalArgumentException.class, () -> wallet.holdPayment(null));
    }

    @Test
    void ReleasePaymentShouldMoveHeldFundsBackToAvailable() {
        wallet.topUp(new BigDecimal("200.00"));
        assertTrue(wallet.holdPayment(new BigDecimal("80.00")));

        wallet.releasePayment(new BigDecimal("30.00"));

        assertEquals(0, new BigDecimal("150.00").compareTo(wallet.getAvailableBalance()));
        assertEquals(0, new BigDecimal("50.00").compareTo(wallet.getHeldBalance()));
        assertEquals(5, wallet.getLedgers().size());
        assertEquals(EntryType.RELEASE, wallet.getLedgers().get(3).getType());
        assertEquals(BalanceBucket.HELD, wallet.getLedgers().get(3).getBucket());
        assertEquals(0, new BigDecimal("-30.00").compareTo(wallet.getLedgers().get(3).getAmount()));
        assertEquals(EntryType.RELEASE, wallet.getLedgers().get(4).getType());
        assertEquals(BalanceBucket.AVAILABLE, wallet.getLedgers().get(4).getBucket());
        assertEquals(0, new BigDecimal("30.00").compareTo(wallet.getLedgers().get(4).getAmount()));
    }

    @Test
    void ReleasePaymentShouldSucceedWhenAmountEqualsHeldBalanceExactly() {
        wallet.topUp(new BigDecimal("100.00"));
        assertTrue(wallet.holdPayment(new BigDecimal("100.00")));

        wallet.releasePayment(new BigDecimal("100.00"));

        assertEquals(0, new BigDecimal("100.00").compareTo(wallet.getAvailableBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(wallet.getHeldBalance()));
    }

    @Test
    void ReleasePaymentShouldThrowWhenExceedingHeldBalance() {
        wallet.topUp(new BigDecimal("100.00"));
        assertTrue(wallet.holdPayment(new BigDecimal("25.00")));

        assertThrows(
                IllegalStateException.class,
                () -> wallet.releasePayment(new BigDecimal("25.01"))
        );
        assertEquals(0, new BigDecimal("75.00").compareTo(wallet.getAvailableBalance()));
        assertEquals(0, new BigDecimal("25.00").compareTo(wallet.getHeldBalance()));
    }

    @Test
    void ReleasePaymentShouldRejectNonPositiveOrNullAmount() {
        assertThrows(IllegalArgumentException.class, () -> wallet.releasePayment(BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> wallet.releasePayment(new BigDecimal("-1.00")));
        assertThrows(IllegalArgumentException.class, () -> wallet.releasePayment(null));
    }

    @Test
    void DeductShouldRemoveHeldFundsPermanentlyWithoutRestoringAvailable() {
        wallet.topUp(new BigDecimal("200.00"));
        assertTrue(wallet.holdPayment(new BigDecimal("120.00")));

        wallet.deduct(new BigDecimal("120.00"));

        assertEquals(0, new BigDecimal("80.00").compareTo(wallet.getAvailableBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(wallet.getHeldBalance()));
        assertEquals(4, wallet.getLedgers().size());
        assertEquals(EntryType.DEDUCTION, wallet.getLedgers().get(3).getType());
        assertEquals(BalanceBucket.HELD, wallet.getLedgers().get(3).getBucket());
        assertEquals(0, new BigDecimal("-120.00").compareTo(wallet.getLedgers().get(3).getAmount()));
    }

    @Test
    void DeductShouldSucceedWhenDeductingPartialHeldBalance() {
        wallet.topUp(new BigDecimal("200.00"));
        assertTrue(wallet.holdPayment(new BigDecimal("100.00")));

        wallet.deduct(new BigDecimal("40.00"));

        assertEquals(0, new BigDecimal("100.00").compareTo(wallet.getAvailableBalance()));
        assertEquals(0, new BigDecimal("60.00").compareTo(wallet.getHeldBalance()));
    }

    @Test
    void DeductShouldThrowWhenExceedingHeldBalance() {
        wallet.topUp(new BigDecimal("100.00"));
        assertTrue(wallet.holdPayment(new BigDecimal("50.00")));

        assertThrows(
                IllegalStateException.class,
                () -> wallet.deduct(new BigDecimal("60.00"))
        );
        assertEquals(0, new BigDecimal("50.00").compareTo(wallet.getAvailableBalance()));
        assertEquals(0, new BigDecimal("50.00").compareTo(wallet.getHeldBalance()));
    }

    @Test
    void DeductShouldRejectsNonPositiveOrNullAmount() {
        assertThrows(IllegalArgumentException.class, () -> wallet.deduct(BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> wallet.deduct(new BigDecimal("-20.00")));
        assertThrows(IllegalArgumentException.class, () -> wallet.deduct(null));
    }
}
