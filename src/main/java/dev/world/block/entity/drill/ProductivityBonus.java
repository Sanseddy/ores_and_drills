package dev.world.block.entity.drill;

/**
 * Factorio-style productivity meter for a mining drill.
 *
 * <p>The meter is a server-owned accumulator measured in {@link #FULL_BAR} units (0.01% of a bonus
 * bar each). It grows only in proportion to work actually paid for: every working tick adds {@code
 * effectivePercent * workNumerator / duration}. Whenever the accumulator reaches a full bar, the
 * drill immediately pays out one extra result of the ore it is currently mining and subtracts one
 * full bar, keeping the remainder. Several bars may be paid in one cycle (and even in one tick)
 * when productivity is above 100%.
 */
public final class ProductivityBonus {
    /** Bar units in one bonus bar: 1/100 of a percent. */
    public static final int FULL_BAR = 10_000;

    /** Factorio 2.0 caps productivity at +300%. */
    public static final int MAX_PERCENT = 300;

    private final int percent;
    private int progress;
    private long fractionNumerator;
    private long fractionDenominator = 1;

    public ProductivityBonus(int percent) {
        if (percent < 0 || percent > MAX_PERCENT) {
            throw new IllegalArgumentException(
                    "Productivity must be within 0.." + MAX_PERCENT + "%: " + percent);
        }
        this.percent = percent;
    }

    public int percent() {
        return percent;
    }

    public boolean isActive() {
        return percent > 0;
    }

    /** Stored server-side bar progress, in {@link #FULL_BAR} units. */
    public int progress() {
        return progress;
    }

    /** Fractional part of one bar unit as an exact stored rational. */
    public long fractionNumerator() {
        return fractionNumerator;
    }

    public long fractionDenominator() {
        return fractionDenominator;
    }

    public void setProgress(int progress) {
        this.progress = Math.floorMod(progress, FULL_BAR);
        this.fractionNumerator = 0;
        this.fractionDenominator = 1;
    }

    /**
     * Loads persisted state without paying any retroactive bonus. Invalid or out-of-range values
     * are normalized into the stored bar instead of being paid out.
     */
    public void loadState(int progress, long fractionNumerator, long fractionDenominator) {
        this.progress = Math.floorMod(progress, FULL_BAR);
        if (fractionDenominator <= 0 || fractionNumerator <= 0) {
            this.fractionNumerator = 0;
            this.fractionDenominator = 1;
            return;
        }
        long num = fractionNumerator % fractionDenominator;
        if (num == 0) {
            this.fractionNumerator = 0;
            this.fractionDenominator = 1;
            return;
        }
        long divisor = gcd(num, fractionDenominator);
        this.fractionNumerator = num / divisor;
        this.fractionDenominator = fractionDenominator / divisor;
    }

    /**
     * Advances the meter for one paid working tick.
     *
     * @param effectivePercent current effective productivity percentage (with modules)
     * @param workNumerator progress actually paid this tick, in 1/100 progress units
     * @param duration progress units in one full mining cycle
     * @return number of full bars reached, i.e. immediate bonus results to pay out
     */
    public int accrue(int effectivePercent, long workNumerator, int duration) {
        return accrueInternal(effectivePercent, workNumerator, duration, true);
    }

    /** Returns what {@link #accrue} would pay this tick without changing the meter. */
    public int previewAccrual(int effectivePercent, long workNumerator, int duration) {
        return accrueInternal(effectivePercent, workNumerator, duration, false);
    }

    private int accrueInternal(
            int effectivePercent, long workNumerator, int duration, boolean commit) {
        if (effectivePercent <= 0 || workNumerator <= 0 || duration <= 0) {
            return 0;
        }

        long numerator = (long) effectivePercent * workNumerator;
        long whole = numerator / duration;
        long remainder = numerator % duration;
        long fracNum = this.fractionNumerator;
        long fracDen = this.fractionDenominator;

        if (remainder > 0) {
            if (fracNum == 0) {
                fracNum = remainder;
                fracDen = duration;
            } else {
                long common = gcd(fracDen, duration);
                long fracScale = duration / common;
                long addScale = fracDen / common;
                if (fracDen <= Long.MAX_VALUE / fracScale
                        && fracNum <= Long.MAX_VALUE / fracScale
                        && remainder <= Long.MAX_VALUE / addScale) {
                    long newDen = fracDen * fracScale;
                    long totalNum = fracNum * fracScale + remainder * addScale;
                    whole += totalNum / newDen;
                    fracNum = totalNum % newDen;
                    fracDen = newDen;
                } else {
                    // Only reachable after a pathological number of differing cycle lengths;
                    // preserve the closest representable bar fraction without overflowing.
                    double sum = (double) fracNum / fracDen + (double) remainder / duration;
                    long extraWhole = (long) Math.floor(sum);
                    long fallbackDen = 1_000_000L;
                    whole += extraWhole;
                    fracNum = Math.round((sum - extraWhole) * fallbackDen);
                    fracDen = fallbackDen;
                }
            }
            if (fracNum == 0) {
                fracDen = 1;
            } else {
                long divisor = gcd(fracNum, fracDen);
                fracNum /= divisor;
                fracDen /= divisor;
            }
        }

        long total = (long) progress + whole;
        long payouts = total / FULL_BAR;
        int newProgress = (int) (total % FULL_BAR);
        if (commit) {
            this.progress = newProgress;
            this.fractionNumerator = fracNum;
            this.fractionDenominator = fracDen;
        }
        return (int) Math.min(Integer.MAX_VALUE, payouts);
    }

    /**
     * Bar fill shown to the player. This is the server accumulator itself, not a forecast of the
     * current cycle; {@code percent}, {@code miningProgress} and {@code miningDuration} are kept
     * only for call-site compatibility.
     */
    public static int visibleProgress(
            int progress, int percent, int miningProgress, int miningDuration) {
        return Math.clamp(progress, 0, FULL_BAR - 1);
    }

    public static int visiblePercent(
            int progress, int percent, int miningProgress, int miningDuration) {
        return visibleProgress(progress, percent, miningProgress, miningDuration) * 100 / FULL_BAR;
    }

    /** Whole-percent view of the stored server meter. */
    public int visiblePercent() {
        return progress * 100 / FULL_BAR;
    }

    /**
     * No bonus is deferred to the end of a cycle under the live accumulator model. Kept for source
     * compatibility with callers from the old cycle-end model.
     */
    @Deprecated
    public int pendingBonusCycles() {
        return 0;
    }

    /** The regular cycle now always inserts one copy; bonus copies are paid live. */
    @Deprecated
    public int cycleOutputMultiplier() {
        return 1;
    }

    /** Kept for source compatibility; the live model pays during paid progress instead. */
    @Deprecated
    public int completeCycle() {
        return 0;
    }

    /** Kept for source compatibility; the live model pays during paid progress instead. */
    @Deprecated
    public int completeCycle(int effectivePercent) {
        return 0;
    }

    @Deprecated
    public static int pendingBonusCycles(int progress, int percent) {
        return 0;
    }

    private static long gcd(long first, long second) {
        long a = Math.abs(first);
        long b = Math.abs(second);
        while (b != 0) {
            long next = a % b;
            a = b;
            b = next;
        }
        return a == 0 ? 1 : a;
    }
}
