package dev.world.geology;

import java.util.List;

/**
 * The settings of the station's one survey slider, from the closest and finest to the widest and
 * coarsest. Each step is a programme and a radius within what the installed scanner allows: a
 * smaller radius spreads the same grid over less ground, so it resolves finer detail. Both sides
 * derive the list from the same two radii, so an index is all the client sends.
 */
public record SurveyPreset(SurveyMode mode, int radius) {
    public static final int COUNT = 6;

    /** Fraction of the scanner's speed every level gains: better electronics stack faster. */
    public static final double SPEED_PER_LEVEL = 0.07D;

    public static List<SurveyPreset> of(int detailedRadius, int regionalRadius) {
        int regional = Math.max(16, regionalRadius);
        // Keep three distinct coarse radii inside the real regional cap even on custom configs
        // where the detailed cap is as large as, or larger than, the regional one.
        int detailed = Math.min(Math.max(16, detailedRadius), regional - 3);
        int coarseSpan = regional - detailed;
        return List.of(
                new SurveyPreset(SurveyMode.DETAILED, Math.max(4, detailed / 4)),
                new SurveyPreset(SurveyMode.DETAILED, detailed / 2),
                new SurveyPreset(SurveyMode.DETAILED, detailed),
                new SurveyPreset(SurveyMode.REGIONAL, detailed + coarseSpan / 3),
                new SurveyPreset(SurveyMode.REGIONAL, detailed + 2 * coarseSpan / 3),
                new SurveyPreset(SurveyMode.REGIONAL, regional));
    }

    /** Preset IDs remain close→wide on the wire; the slider increases precision to the right. */
    public static double sliderPosition(int preset) {
        return 1.0D - Math.clamp(preset, 0, COUNT - 1) / (double) (COUNT - 1);
    }

    public static int fromSlider(double value) {
        return (int) Math.round((1.0D - Math.clamp(value, 0.0D, 1.0D)) * (COUNT - 1));
    }

    /** Startup and active pulses are billed; processing and finishing do not consume FE. */
    public static long energyCost(int startupTicks, int pulseTicks, int energyPerTick) {
        return ((long) Math.max(0, startupTicks) + Math.max(0, pulseTicks))
                * Math.max(0, energyPerTick);
    }

    public static SurveyPreset at(int index, int detailedRadius, int regionalRadius) {
        List<SurveyPreset> presets = of(detailedRadius, regionalRadius);
        return presets.get(Math.max(0, Math.min(presets.size() - 1, index)));
    }

    /**
     * Pulsing time of a preset: the programme's configured time for its full radius, less for a
     * smaller area, and shorter with every scanner level.
     *
     * @param baseTicks configured duration of the programme
     * @param maximumRadius the programme's full radius at this level
     */
    public static int durationTicks(int baseTicks, int radius, int maximumRadius, int level) {
        double area = Math.min(1.0D, radius / (double) Math.max(1, maximumRadius));
        double speed = 1.0D - SPEED_PER_LEVEL * ScannerUpgrade.clamp(level);
        return Math.max(40, (int) Math.round(baseTicks * (0.4D + 0.6D * area) * speed));
    }

    /**
     * Ambient noise relative to a 512-block survey of the same programme. A narrow scan stacks more
     * useful returns per area; a wide scan trades sensitivity to weak veins for coverage. The
     * bounded curve keeps even extreme server configurations usable.
     */
    public static double areaNoiseFactor(double radius) {
        double range = Math.max(1.0D, radius);
        return 1.0D + 0.70D * (range - 512.0D) / (range + 800.0D);
    }

    /** Map cell edge of the preset at a scanner level, in blocks. */
    public double cellSize(int level) {
        return radius * 2.0D / ScannerUpgrade.resolution(mode, level);
    }
}
