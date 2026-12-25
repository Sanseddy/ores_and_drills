package dev.world.block.entity.drill;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.world.item.DrillModuleItem.Grade;
import org.junit.jupiter.api.Test;

class DrillModuleMathTest {
    @Test
    void matchesFactorio11110Prototypes() {
        // Independent expected tuples: speed, energy consumption, productivity.
        int[][] expected = {
            {20, 50, 0}, {30, 60, 0}, {50, 70, 0},
            {-5, 40, 4}, {-10, 60, 6}, {-15, 80, 10},
            {0, -30, 0}, {0, -40, 0}, {0, -50, 0}
        };
        Grade[] grades = Grade.values();
        assertEquals(expected.length, grades.length);
        for (int i = 0; i < grades.length; i++) {
            Grade g = grades[i];
            assertArrayEquals(expected[i], new int[] {g.speed, g.energy, g.productivity}, g.id);
        }
    }

    @Test
    void addsEnergyEffectsThenAppliesTwentyPercentFloor() {
        assertEquals(80, DrillModuleMath.energyCost(80, 0));
        assertEquals(16, DrillModuleMath.energyCost(80, -150));
        assertEquals(-80, DrillModuleMath.effectiveEnergyBonus(-150));
        assertEquals(
                160,
                DrillModuleMath.energyCost(
                        80,
                        Grade.SPEED_3.energy
                                + Grade.EFFICIENCY_3.energy
                                + Grade.PRODUCTIVITY_3.energy));
        assertEquals(17, DrillModuleMath.energyCost(81, -80));
        assertEquals(0, DrillModuleMath.energyCost(0, 240));
        assertEquals(Integer.MAX_VALUE, DrillModuleMath.energyCost(Integer.MAX_VALUE, 240));
    }

    @Test
    void carriesFractionalSpeedExactlyOverWorkingTicks() {
        assertProgress(13, 30, 71, 1_199, 90);
        assertProgress(1, -45, 99, 54, 45);
        assertProgress(3, 0, 211, 633, 0);
    }

    private static void assertProgress(int base, int bonus, int ticks, int progress, int carry) {
        int whole = 0;
        int remainder = 0;
        for (int tick = 0; tick < ticks; tick++) {
            long scaled = DrillModuleMath.scaledProgress(base, bonus, remainder);
            whole += (int) (scaled / DrillModuleMath.PERCENT);
            remainder = (int) (scaled % DrillModuleMath.PERCENT);
        }
        assertEquals(progress, whole);
        assertEquals(carry, remainder);
    }

    @Test
    void moduleProductivityAccruesLiveAndKeepsRemainder() {
        ProductivityBonus bonus = new ProductivityBonus(20);
        bonus.setProgress(8_500);
        int effective = bonus.percent() + Grade.PRODUCTIVITY_3.productivity;
        assertEquals(0, ProductivityBonus.pendingBonusCycles(bonus.progress(), effective));
        assertEquals(8_500, bonus.progress());
        for (int tick = 0; tick < 4; tick++) {
            assertEquals(0, bonus.accrue(effective, 100, 10));
        }
        assertEquals(9_700, bonus.progress());
        assertEquals(1, bonus.accrue(effective, 100, 10));
        assertEquals(0, bonus.progress());
        assertEquals(20, bonus.percent());
    }
}
