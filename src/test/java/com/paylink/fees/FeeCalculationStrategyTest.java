package com.paylink.fees;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.paylink.adapters.persistence.entity.FeeTierRecord;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class FeeCalculationStrategyTest {
    private final FeeStrategyFactory factory = new FeeStrategyFactory(List.of(
            new FixedFeeStrategy(), new PercentageFeeStrategy(), new TieredFeeStrategy()));

    @Test
    void shouldCalculateFixedAndPercentageFeesWithMinimum() {
        assertEquals(new BigDecimal("2.50"), factory.calculate("FIXED", new BigDecimal("100"),
                new BigDecimal("2.50"), BigDecimal.ZERO, List.of()));
        assertEquals(new BigDecimal("1.00"), factory.calculate("PERCENT", new BigDecimal("20.00"),
                new BigDecimal("0.015"), new BigDecimal("1.00"), List.of()));
        assertEquals(new BigDecimal("3.00"), factory.calculate("PERCENT", new BigDecimal("200.00"),
                new BigDecimal("0.015"), new BigDecimal("1.00"), List.of()));
    }

    @Test
    void shouldChooseTierAndUseHighestTierAboveAllBounds() {
        List<FeeTierRecord> tiers = List.of(
                new FeeTierRecord(1L, 3L, new BigDecimal("100.00"), new BigDecimal("1.00")),
                new FeeTierRecord(2L, 3L, new BigDecimal("500.00"), new BigDecimal("3.00")));
        assertEquals(new BigDecimal("1.00"), factory.calculate("TIERED", new BigDecimal("50.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, tiers));
        assertEquals(new BigDecimal("3.00"), factory.calculate("TIERED", new BigDecimal("900.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, tiers));
        assertThrows(IllegalArgumentException.class, () -> factory.calculate("UNKNOWN", BigDecimal.ONE,
                BigDecimal.ZERO, BigDecimal.ZERO, List.of()));
    }
}
