package dev.world.level.levelgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OreVisualStagesTest {
    @Test
    void normalStageShowsExactlyTheOriginalSpeckCount() {
        assertEquals(1.0D, OreVisualStages.fillFactor(OreVisualStages.NORMAL_STAGE));
        assertTrue(OreVisualStages.fillFactor(0) <= 0.25D);
        assertTrue(OreVisualStages.maximumFillFactor() > 1.0D);
    }

    @Test
    void speckFillFactorsGrowUntilHighestSpeckStage() {
        for (int stage = 1; stage < OreVisualStages.COUNT; stage++) {
            assertTrue(OreVisualStages.fillFactor(stage) > OreVisualStages.fillFactor(stage - 1));
        }
        assertEquals(
                OreVisualStages.maximumFillFactor(),
                OreVisualStages.fillFactor(OreVisualStages.COUNT - 1));
    }

    @Test
    void stagesUseTheConfiguredRanges() {
        int[] boundaries = {8, 18, 32, 48, 80, 128, 160, 200, 255};
        assertEquals(OreVisualStages.COUNT - 1, boundaries.length);
        for (int stage = 0; stage < boundaries.length; stage++) {
            assertEquals(stage, OreVisualStages.stageFor(boundaries[stage]));
            assertEquals(stage + 1, OreVisualStages.stageFor(boundaries[stage] + 1));
        }
    }

    @Test
    void stageFollowsTheAbsoluteRemainingAmount() {
        assertEquals(0, OreVisualStages.stageFor(0));
        assertEquals(0, OreVisualStages.stageFor(1));
        assertEquals(
                OreVisualStages.COUNT - 1,
                OreVisualStages.stageFor(OreDepositData.MAXIMUM_ORE_AMOUNT));
        assertEquals(OreVisualStages.COUNT - 1, OreVisualStages.stageFor(Integer.MAX_VALUE));
        int previous = 0;
        for (int ore = 1; ore <= OreDepositData.MAXIMUM_ORE_AMOUNT; ore++) {
            int stage = OreVisualStages.stageFor(ore);
            assertTrue(stage >= previous);
            previous = stage;
        }
    }
}
