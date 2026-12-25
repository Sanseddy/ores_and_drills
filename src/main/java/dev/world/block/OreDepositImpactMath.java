package dev.world.block;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongPredicate;
import java.util.function.LongUnaryOperator;

/**
 * Pure arithmetic behind {@link OreDepositImpactDamage}: how much a hit costs and which blocks of a
 * physical vein lose it. Positions are packed longs; the caller supplies how to reach neighbours.
 */
public final class OreDepositImpactMath {
    /** Effective braking speed, in blocks per second. */
    public static final double LIGHT_IMPACT_SPEED = 3.0D;

    public static final double MEDIUM_IMPACT_SPEED = 6.0D;
    public static final double HEAVY_IMPACT_SPEED = 10.0D;
    public static final double MAX_DAMAGE_SPEED = 18.0D;

    static final double LIGHT_IMPACT_LOSS = 0.01D;
    static final double MEDIUM_IMPACT_LOSS = 0.04D;
    static final double HEAVY_IMPACT_LOSS = 0.10D;
    static final double MAX_IMPACT_LOSS = 0.15D;

    /** A local hit cannot damage ore three or more blocks from its contact area. */
    static final int IMPACT_RADIUS = 3;

    /** Large jumps are pose corrections, not reliable physics samples. */
    private static final double MAX_VELOCITY_CHANGE = 150.0D;

    /** Products like 0.07 * 10000 land a hair below a whole number in floating point. */
    private static final double WHOLE_UNIT_TOLERANCE = 1.0E-9D;

    private OreDepositImpactMath() {}

    /**
     * Estimate the speed stopped along the braking axis, rather than counting all tangential motion
     * as a hit. Unchanged kinetic speed (turning) and acceleration are not crashes. A rebound may
     * stop an incoming component, but cannot spend more than that component.
     */
    public static double brakingSpeed(
            double x, double y, double z, double nextX, double nextY, double nextZ) {
        double dx = x - nextX, dy = y - nextY, dz = z - nextZ;
        double changeSquared = dx * dx + dy * dy + dz * dz;
        if (!(changeSquared >= LIGHT_IMPACT_SPEED * LIGHT_IMPACT_SPEED
                && changeSquared <= MAX_VELOCITY_CHANGE * MAX_VELOCITY_CHANGE)) {
            return 0.0D;
        }
        double change = Math.sqrt(changeSquared);
        double incoming = (x * dx + y * dy + z * dz) / change;
        // |before|^2 - |after|^2 = change * (2 * incoming - change).
        // Require a genuine loss of kinetic speed, rather than numerical drift in a turn.
        if (!(change * (2.0D * incoming - change) >= 1.0D)) {
            return 0.0D;
        }
        return Math.min(change, incoming);
    }

    /** Whether the braking sample merits scanning the body for ore. */
    public static boolean isDamaging(double speedLost) {
        return Double.isFinite(speedLost) && speedLost >= LIGHT_IMPACT_SPEED;
    }

    /** Bounded severity curve: light contacts have a cost, harder hits ramp up smoothly. */
    static double lossShare(double speedLost) {
        if (!isDamaging(speedLost)) return 0.0D;
        if (speedLost >= MAX_DAMAGE_SPEED) return MAX_IMPACT_LOSS;
        if (speedLost >= HEAVY_IMPACT_SPEED) {
            double t = (speedLost - HEAVY_IMPACT_SPEED) / (MAX_DAMAGE_SPEED - HEAVY_IMPACT_SPEED);
            return HEAVY_IMPACT_LOSS + t * (MAX_IMPACT_LOSS - HEAVY_IMPACT_LOSS);
        }
        if (speedLost >= MEDIUM_IMPACT_SPEED) {
            double t =
                    (speedLost - MEDIUM_IMPACT_SPEED) / (HEAVY_IMPACT_SPEED - MEDIUM_IMPACT_SPEED);
            return MEDIUM_IMPACT_LOSS + t * (HEAVY_IMPACT_LOSS - MEDIUM_IMPACT_LOSS);
        }
        double t = (speedLost - LIGHT_IMPACT_SPEED) / (MEDIUM_IMPACT_SPEED - LIGHT_IMPACT_SPEED);
        return LIGHT_IMPACT_LOSS + t * (MEDIUM_IMPACT_LOSS - LIGHT_IMPACT_LOSS);
    }

    /**
     * Whole ore units for an exact loss: the fraction becomes one more unit with that chance, so a
     * small block loses ore as often as its share says rather than a unit on every hit.
     *
     * @param roll a uniform random number in [0, 1)
     */
    static int roundUnits(double units, double roll) {
        if (units <= 0.0D) {
            return 0;
        }
        double whole = Math.floor(units + WHOLE_UNIT_TOLERANCE);
        double fraction = Math.max(0.0D, units - whole);
        return (int) Math.min(Integer.MAX_VALUE, whole + (roll < fraction ? 1.0D : 0.0D));
    }

    /**
     * Ore each block loses to one hit. Only the outermost layer that still holds ore is hit, so the
     * vein wears down from its edges and the layers behind it wait until that layer is empty. There
     * every block loses {@code share} of its original ore scaled by how near the epicentre it is
     * ({@code weights}), never more than it holds.
     *
     * @param rolls a uniform random number in [0, 1) per block, see {@link #roundUnits}
     */
    static int[] erodeOutline(
            double share,
            int[] remaining,
            int[] initial,
            int[] depths,
            double[] weights,
            double[] rolls) {
        int[] losses = new int[remaining.length];
        int outline = Integer.MAX_VALUE;
        for (int index = 0; index < remaining.length; index++) {
            if (remaining[index] > 0) {
                outline = Math.min(outline, depths[index]);
            }
        }
        for (int index = 0; index < remaining.length; index++) {
            if (remaining[index] > 0 && depths[index] == outline) {
                double original = Math.max(initial[index], remaining[index]);
                double exact = share * weights[index] * original;
                losses[index] = Math.min(remaining[index], roundUnits(exact, rolls[index]));
            }
        }
        return losses;
    }

    static double localImpactWeight(int squaredDistance) {
        return Math.max(0.0D, 1.0D - squaredDistance / (double) (IMPACT_RADIUS * IMPACT_RADIUS));
    }

    /**
     * How deep inside the vein each target block lies: 0 on its surface (a face open to anything
     * that is not part of the vein), 1 just beneath it, and so on. Exhausted blocks belong to the
     * shape, so an emptied surface keeps covering the layer behind it.
     *
     * @param shape every block of the vein
     * @param inShape whether a position is one of {@code shape}
     * @param neighbours the six face neighbours of a position
     */
    static int[] edgeDepths(
            long[] shape, LongPredicate inShape, long[] targets, LongUnaryOperator[] neighbours) {
        Map<Long, Integer> depths = new HashMap<>(shape.length * 2);
        ArrayDeque<Long> queue = new ArrayDeque<>();
        for (long pos : shape) {
            for (LongUnaryOperator neighbour : neighbours) {
                if (!inShape.test(neighbour.applyAsLong(pos))) {
                    depths.put(pos, 0);
                    queue.add(pos);
                    break;
                }
            }
        }
        while (!queue.isEmpty()) {
            long pos = queue.poll();
            int next = depths.get(pos) + 1;
            for (LongUnaryOperator neighbour : neighbours) {
                long adjacent = neighbour.applyAsLong(pos);
                if (inShape.test(adjacent) && !depths.containsKey(adjacent)) {
                    depths.put(adjacent, next);
                    queue.add(adjacent);
                }
            }
        }
        int[] result = new int[targets.length];
        for (int index = 0; index < targets.length; index++) {
            result[index] = depths.getOrDefault(targets[index], 0);
        }
        return result;
    }
}
