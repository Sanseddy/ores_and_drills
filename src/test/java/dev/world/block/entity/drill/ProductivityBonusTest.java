package dev.world.block.entity.drill;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ProductivityBonusTest {
    @Test
    void twentyPercentPaysOneBonusEveryFifthCycle() {
        ProductivityBonus bonus = new ProductivityBonus(20);
        int payouts = 0;
        for (int tick = 0; tick < 100; tick++) {
            payouts += bonus.accrue(20, 100, 10);
        }

        assertEquals(2, payouts);
        assertEquals(0, bonus.progress());
    }

    @Test
    void fortyFivePercentPaysMidCycleAndCarriesRemainder() {
        ProductivityBonus bonus = new ProductivityBonus(45);
        for (int tick = 0; tick < 20; tick++) {
            assertEquals(0, bonus.accrue(45, 100, 10));
        }
        assertEquals(9_000, bonus.progress());

        assertEquals(0, bonus.accrue(45, 100, 10));
        assertEquals(9_450, bonus.progress());
        assertEquals(0, bonus.accrue(45, 100, 10));
        assertEquals(9_900, bonus.progress());
        assertEquals(1, bonus.accrue(45, 100, 10));
        assertEquals(350, bonus.progress());
        for (int tick = 0; tick < 7; tick++) {
            assertEquals(0, bonus.accrue(45, 100, 10));
        }
        assertEquals(3_500, bonus.progress());
    }

    @Test
    void productivityAboveOneHundredPaysSeveralBonusesPerCycle() {
        ProductivityBonus bonus = new ProductivityBonus(250);

        assertEquals(0, bonus.accrue(250, 100, 4));
        assertEquals(6_250, bonus.progress());
        assertEquals(1, bonus.accrue(250, 100, 4));
        assertEquals(2_500, bonus.progress());
        assertEquals(0, bonus.accrue(250, 100, 4));
        assertEquals(8_750, bonus.progress());
        assertEquals(1, bonus.accrue(250, 100, 4));
        assertEquals(5_000, bonus.progress());

        int payouts = 0;
        for (int tick = 0; tick < 4; tick++) {
            payouts += bonus.accrue(250, 100, 4);
        }
        assertEquals(3, payouts);
        assertEquals(0, bonus.progress());
    }

    @Test
    void longRunAverageMatchesProductivityExactly() {
        ProductivityBonus bonus = new ProductivityBonus(70);
        int payouts = 0;
        for (int tick = 0; tick < 1_000; tick++) {
            payouts += bonus.accrue(70, 1_300, 650);
        }

        assertEquals(14, payouts);
        assertEquals(0, bonus.progress());
    }

    @Test
    void fractionalTickWorkDoesNotDriftOverManyTicks() {
        ProductivityBonus bonus = new ProductivityBonus(33);
        int payouts = 0;
        for (int tick = 0; tick < 700; tick++) {
            payouts += bonus.accrue(33, 100, 7);
        }

        assertEquals(33, payouts);
        assertEquals(0, bonus.progress());
    }

    @Test
    void previewDoesNotChangeTheMeter() {
        ProductivityBonus bonus = new ProductivityBonus(45);
        bonus.loadState(9_900, 0, 1);
        assertEquals(1, bonus.previewAccrual(45, 100, 10));
        assertEquals(9_900, bonus.progress());
        assertEquals(1, bonus.accrue(45, 100, 10));
        assertEquals(350, bonus.progress());
    }

    @Test
    void fractionalRemainderSurvivesPersistenceAndContinuedAccrual() {
        ProductivityBonus bonus = new ProductivityBonus(1);
        bonus.loadState(0, 1, 3);
        assertEquals(0, bonus.accrue(1, 100, 7));
        assertEquals(14, bonus.progress());
        assertEquals(13, bonus.fractionNumerator());
        assertEquals(21, bonus.fractionDenominator());

        ProductivityBonus restored = new ProductivityBonus(1);
        restored.loadState(
                bonus.progress(), bonus.fractionNumerator(), bonus.fractionDenominator());
        assertEquals(0, restored.accrue(1, 100, 7));
        assertEquals(28, restored.progress());
        assertEquals(19, restored.fractionNumerator());
        assertEquals(21, restored.fractionDenominator());
    }

    @Test
    void visibleProgressIsTheStoredServerValueNotACycleForecast() {
        assertEquals(0, ProductivityBonus.visiblePercent(0, 20, 0, 40));
        assertEquals(40, ProductivityBonus.visiblePercent(4_000, 20, 40, 40));
        assertEquals(90, ProductivityBonus.visiblePercent(9_000, 45, 10, 10));
        assertEquals(50, ProductivityBonus.visiblePercent(5_000, 0, 3, 4));
        assertEquals(9_000, ProductivityBonus.visibleProgress(9_000, 45, 40, 10));
    }

    @Test
    void storedProgressIsNormalizedAndLoadNeverPaysRetroactively() {
        ProductivityBonus bonus = new ProductivityBonus(20);
        bonus.setProgress(12_500);
        assertEquals(2_500, bonus.progress());

        bonus.loadState(9_000, 0, 1);
        assertEquals(9_000, bonus.progress());
        bonus.loadState(-1, 5, 0);
        assertEquals(9_999, bonus.progress());
    }

    @Test
    void productivityOutsideFactorioLimitsIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new ProductivityBonus(-1));
        assertThrows(
                IllegalArgumentException.class,
                () -> new ProductivityBonus(ProductivityBonus.MAX_PERCENT + 1));
    }
}
