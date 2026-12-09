package dev.world.level.levelgen;

/**
 * Visual fill stages of an ore deposit block. Speck fill factors are relative to the original ore
 * texture: {@code 1.0} shows the detected specks, lower factors remove them and higher factors add
 * extra ones. At the final stage, a procedural opening reveals the full block face.
 *
 * <p>The stage is derived from the absolute remaining amount through fixed ranges, so deposit tier,
 * ore type and a block's original amount do not take part here.
 */
public final class OreVisualStages {
    private static final double[] FILL_FACTORS = {
        0.20D, 0.34D, 0.48D, 0.64D, 0.82D, 1.0D, 1.14D, 1.30D, 1.45D, 1.6D
    };

    /** Maximum remaining ore for each stage except the last, which has no visual upper bound. */
    private static final int[] STAGE_MAXIMUM_ORE = {8, 18, 32, 48, 80, 128, 160, 200, 255};

    public static final int COUNT = FILL_FACTORS.length;
    public static final int NORMAL_STAGE = 5;

    private OreVisualStages() {}

    public static int stageFor(int remainingOre) {
        for (int stage = 0; stage < STAGE_MAXIMUM_ORE.length; stage++) {
            if (remainingOre <= STAGE_MAXIMUM_ORE[stage]) {
                return stage;
            }
        }
        return COUNT - 1;
    }

    public static double fillFactor(int stage) {
        return FILL_FACTORS[clamp(stage)];
    }

    public static double maximumFillFactor() {
        return FILL_FACTORS[FILL_FACTORS.length - 1];
    }

    public static int clamp(int stage) {
        return Math.max(0, Math.min(COUNT - 1, stage));
    }
}
