package dev.world.block;

import dev.world.level.levelgen.OreDepositData;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.function.LongUnaryOperator;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/**
 * A verified wall contact can chip the nearby outline of a physical ore vein without dropping
 * items. The opposite edge, the inner layers and ore outside the body are not affected. A stronger
 * sample of the same crash spends only its additional share in the first contact area.
 */
public final class OreDepositImpactDamage {
    /** Long enough that a crash and the bounces right after it usually count as one impact. */
    static final int IMMUNITY_TICKS = 20;

    private static final int PRUNE_THRESHOLD = 256;

    /** The vein is worn down in plan view: only its outline in x/z is an edge. */
    private static final LongUnaryOperator[] HORIZONTAL_NEIGHBOURS =
            Direction.Plane.HORIZONTAL.stream()
                    .map(direction -> (LongUnaryOperator) pos -> BlockPos.offset(pos, direction))
                    .toArray(LongUnaryOperator[]::new);

    private static final Map<ServerLevel, Map<UUID, Hit>> LAST_HITS = new WeakHashMap<>();

    private OreDepositImpactDamage() {}

    /**
     * Apply one confirmed local hit. Contact detection only runs for a qualifying new crash and
     * only over loaded body chunks, never in the native physics callback.
     */
    public static void onBodyImpact(
            ServerLevel level,
            UUID bodyId,
            double impactSpeed,
            Supplier<List<OreDepositData.PhysicalVein>> bodyVeins,
            Function<List<OreDepositData.PhysicalVein>, LongOpenHashSet> findContacts) {
        double share = OreDepositImpactMath.lossShare(impactSpeed);
        if (share <= 0.0D) return;

        Map<UUID, Hit> lastHits = LAST_HITS.computeIfAbsent(level, ignored -> new HashMap<>());
        Hit previous = lastHits.get(bodyId);
        long now = level.getGameTime();
        boolean sameCrash = previous != null && now - previous.tick() < IMMUNITY_TICKS;
        double alreadyTaken = sameCrash ? previous.share() : 0.0D;
        if (share <= alreadyTaken) return;

        List<OreDepositData.PhysicalVein> veins = bodyVeins.get();
        if (veins.isEmpty()) return;
        LongOpenHashSet contacts = sameCrash ? previous.contacts() : findContacts.apply(veins);
        if (contacts.isEmpty()) return;
        if (lastHits.size() >= PRUNE_THRESHOLD) {
            lastHits.values().removeIf(hit -> now - hit.tick() >= IMMUNITY_TICKS);
        }
        lastHits.put(bodyId, new Hit(sameCrash ? previous.tick() : now, share, contacts));
        for (OreDepositData.PhysicalVein vein : veins) {
            erode(level, vein, contacts, share - alreadyTaken);
        }
    }

    private static void erode(
            ServerLevel level,
            OreDepositData.PhysicalVein vein,
            LongOpenHashSet contacts,
            double share) {
        List<OreDepositData.VeinBlock> blocks = vein.activeBlocks();
        double[] weights = new double[blocks.size()];
        boolean hasNearbyOre = false;
        for (int index = 0; index < blocks.size(); index++) {
            double weight = contactWeight(blocks.get(index).pos(), contacts);
            weights[index] = weight;
            hasNearbyOre |= weight > 0;
        }
        if (!hasNearbyOre) return;

        int[] remaining = new int[blocks.size()];
        int[] initial = new int[blocks.size()];
        long[] columns = new long[blocks.size()];
        double[] rolls = new double[blocks.size()];
        for (int index = 0; index < blocks.size(); index++) {
            var block = blocks.get(index);
            remaining[index] = block.remainingOre();
            initial[index] = block.initialOre();
            columns[index] = column(block.pos().asLong());
            if (weights[index] > 0) rolls[index] = level.getRandom().nextDouble();
        }

        LongOpenHashSet footprint = new LongOpenHashSet();
        LongIterator shape = vein.shape().iterator();
        while (shape.hasNext()) footprint.add(column(shape.nextLong()));
        int[] depths =
                OreDepositImpactMath.edgeDepths(
                        footprint.toLongArray(),
                        footprint::contains,
                        columns,
                        HORIZONTAL_NEIGHBOURS);
        OreDepositData.depleteVeinByImpact(
                level,
                vein,
                OreDepositImpactMath.erodeOutline(
                        share, remaining, initial, depths, weights, rolls));
    }

    private static double contactWeight(BlockPos pos, LongOpenHashSet contacts) {
        if (contacts.contains(pos.asLong())) return 1.0D;
        int radius = OreDepositImpactMath.IMPACT_RADIUS;
        int best = radius * radius;
        if (contacts.size() <= 32) {
            var points = contacts.iterator();
            while (points.hasNext()) {
                long point = points.nextLong();
                int dx = BlockPos.getX(point) - pos.getX();
                int dy = BlockPos.getY(point) - pos.getY();
                int dz = BlockPos.getZ(point) - pos.getZ();
                if (Math.abs(dx) < radius && Math.abs(dy) < radius && Math.abs(dz) < radius) {
                    best = Math.min(best, dx * dx + dy * dy + dz * dz);
                }
            }
            return OreDepositImpactMath.localImpactWeight(best);
        }
        for (int x = 1 - radius; x < radius; x++) {
            for (int y = 1 - radius; y < radius; y++) {
                for (int z = 1 - radius; z < radius; z++) {
                    int squared = x * x + y * y + z * z;
                    if (squared < best
                            && contacts.contains(BlockPos.offset(pos.asLong(), x, y, z))) {
                        best = squared;
                    }
                }
            }
        }
        return OreDepositImpactMath.localImpactWeight(best);
    }

    /** The vertical column a packed position stands in, as a position at y 0. */
    private static long column(long pos) {
        return BlockPos.asLong(BlockPos.getX(pos), 0, BlockPos.getZ(pos));
    }

    /** The crash start, greatest share reserved so far, and the original local contacts. */
    private record Hit(long tick, double share, LongOpenHashSet contacts) {}
}
