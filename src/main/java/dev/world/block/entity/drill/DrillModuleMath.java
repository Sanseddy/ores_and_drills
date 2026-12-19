package dev.world.block.entity.drill;

/** Integer-only module arithmetic; percentage modifiers from the slots add before clamping. */
public final class DrillModuleMath {
    public static final int PERCENT = 100;
    private static final int MIN_MULTIPLIER = 20;

    private DrillModuleMath() {}

    public static int effectiveEnergyBonus(int bonus) {
        return Math.max(MIN_MULTIPLIER - PERCENT, bonus);
    }

    /** Active energy draw, rounded up to whole FE. Zero base cost stays zero. */
    public static int energyCost(int baseCost, int bonus) {
        if (baseCost <= 0) return 0;
        long multiplier = (long) PERCENT + effectiveEnergyBonus(bonus);
        return (int)
                Math.min(Integer.MAX_VALUE, ((long) baseCost * multiplier + PERCENT - 1) / PERCENT);
    }

    /** Returns progress with two decimal places. Carry the remainder into the next work tick. */
    public static long scaledProgress(int baseProgress, int bonus, int remainder) {
        long multiplier = Math.max(MIN_MULTIPLIER, (long) PERCENT + bonus);
        return (long) baseProgress * multiplier + remainder;
    }
}
