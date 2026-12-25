package dev.world.block.entity.drill;

/**
 * Render-time clock for a looping drill work animation. Rotation speed follows simple visual
 * inertia: it ramps up smoothly while work is paid for, coasts down quickly but smoothly when power
 * stops, and remembers its current speed so a restart continues from where it slowed to. Ore load
 * steers both ramps: harder ore slows spin-up and brakes the bit faster when power is cut. Nothing
 * here touches mining progress, drops, energy or fluids.
 */
public final class DrillAnimationClock {
    public static final double WORK_SPEED = 2.0D;

    private static final double TICKS_PER_SECOND = 20.0D;

    /** Flywheel factor: heavier rotor makes both ramps longer. */
    private static final double INERTIA = 1.3D;

    private static final double SPIN_UP_SECONDS = 0.25D * INERTIA;
    private static final double SPIN_DOWN_SECONDS = 0.20D * INERTIA;
    private static final double LOAD_SPIN_UP = 0.8D;
    private static final double LOAD_BRAKE = 0.7D;
    private static final double MIN_ORE_RESISTANCE = 0.25D;
    private static final double MAX_ORE_RESISTANCE = 1.0D;
    private static final double HARDNESS_FOR_FULL_RESISTANCE = 3.0D;
    private static final double DEFAULT_ORE_RESISTANCE = 0.35D;
    private static final double STOP_EPSILON = 1.0E-9D;

    private double lastSeekTime = Double.NaN;
    private double animationTime;
    private double speed;

    /**
     * Advances by elapsed render time. The first call only anchors the clock. A full-speed tick
     * advances the animation exactly as before ({@code elapsed * WORK_SPEED}); ramping ticks
     * advance by the average of the start and end speeds during that render interval.
     */
    public double advance(double seekTime, boolean running) {
        return advance(seekTime, running, DEFAULT_ORE_RESISTANCE);
    }

    /**
     * @param oreResistance normalized visual ore load in {@code 0..1}; see {@link
     *     #resistanceFromHardness(float)}
     */
    public double advance(double seekTime, boolean running, double oreResistance) {
        if (!Double.isFinite(seekTime)) {
            return animationTime;
        }
        if (Double.isNaN(lastSeekTime)) {
            lastSeekTime = seekTime;
            return animationTime;
        }
        double elapsedTicks = seekTime - lastSeekTime;
        lastSeekTime = seekTime;
        if (!(elapsedTicks > 0.0D) || !Double.isFinite(elapsedTicks)) {
            return animationTime;
        }

        double load = clampResistance(oreResistance);
        double elapsedSeconds = elapsedTicks / TICKS_PER_SECOND;
        double startSpeed = speed;
        double endSpeed = startSpeed;
        double rampSeconds = 0.0D;
        double cruiseSeconds = 0.0D;

        if (running) {
            double spinUp = SPIN_UP_SECONDS * (1.0D + LOAD_SPIN_UP * load);
            double rate = 1.0D / spinUp;
            double delta = Math.min(1.0D - startSpeed, rate * elapsedSeconds);
            endSpeed = startSpeed + delta;
            rampSeconds = delta / rate;
            cruiseSeconds = elapsedSeconds - rampSeconds;
        } else if (startSpeed > 0.0D) {
            double spinDown = SPIN_DOWN_SECONDS / (1.0D + LOAD_BRAKE * load);
            double rate = 1.0D / spinDown;
            double delta = Math.min(startSpeed, rate * elapsedSeconds);
            endSpeed = startSpeed - delta;
            rampSeconds = delta / rate;
        }

        double distance = (startSpeed + endSpeed) * 0.5D * rampSeconds + endSpeed * cruiseSeconds;
        animationTime += distance * TICKS_PER_SECOND * WORK_SPEED;
        speed = endSpeed < STOP_EPSILON ? 0.0D : Math.min(1.0D, endSpeed);
        return animationTime;
    }

    /** Current normalized rotation speed in {@code 0..1}; 1 is normal working speed. */
    public double speed() {
        return speed;
    }

    /**
     * Maps a block's destroy-time hardness to a normalized visual ore load. Unknown values use the
     * default load, while negative/unbreakable values count as the hardest load; soft blocks still
     * cause some resistance.
     */
    public static double resistanceFromHardness(float hardness) {
        if (Float.isNaN(hardness)) {
            return DEFAULT_ORE_RESISTANCE;
        }
        if (!Float.isFinite(hardness) || hardness < 0.0F) {
            return MAX_ORE_RESISTANCE;
        }
        return Math.max(
                MIN_ORE_RESISTANCE,
                Math.min(MAX_ORE_RESISTANCE, hardness / HARDNESS_FOR_FULL_RESISTANCE));
    }

    public static double defaultOreResistance() {
        return DEFAULT_ORE_RESISTANCE;
    }

    private static double clampResistance(double oreResistance) {
        if (!Double.isFinite(oreResistance)) {
            return DEFAULT_ORE_RESISTANCE;
        }
        return Math.max(0.0D, Math.min(1.0D, oreResistance));
    }
}
