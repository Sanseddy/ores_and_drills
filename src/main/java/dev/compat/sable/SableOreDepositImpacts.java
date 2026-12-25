package dev.compat.sable;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.world.block.OreDepositImpactDamage;
import dev.world.block.OreDepositImpactMath;
import dev.world.level.levelgen.OreDepositData;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Detects impacts of Sable sub-levels the way R.E.P.O. does for valuables: by sudden braking of the
 * body between two ticks. It uses the direction of braking, not the direction of travel at the
 * moment of contact. The linear velocity samples are in blocks per second.
 *
 * <p>Everything runs after the level tick, outside Sable's native physics step: per-block collision
 * callbacks are invoked from inside that step, where touching chunks or changing blocks stalls the
 * server, and they make every deposit in the world a costlier collider.
 */
public final class SableOreDepositImpacts {
    private static final int SETTLE_TICKS = 3;
    private static final Map<ServerSubLevel, Sample> LAST_SAMPLES = new WeakHashMap<>();

    private static final class Sample {
        final Vector3d velocity = new Vector3d();
        final Pose3d pose = new Pose3d();
        long tick = Long.MIN_VALUE;
        long firstTick;
    }

    private SableOreDepositImpacts() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SableOreDepositImpacts::onLevelTick);
    }

    private static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        for (SubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel instanceof ServerSubLevel body && !body.isRemoved()) {
                checkImpact(level, body);
            }
        }
    }

    private static void checkImpact(ServerLevel level, ServerSubLevel body) {
        Vector3d velocity = body.latestLinearVelocity;
        Pose3dc pose = body.logicalPose();
        Vector3dc position = pose.position();
        long tick = level.getGameTime();
        Sample sample = LAST_SAMPLES.computeIfAbsent(body, ignored -> new Sample());
        Vector3d last = sample.velocity;
        double impactSpeed = 0.0D;
        if (sample.tick != tick - 1) {
            sample.firstTick = tick;
        }
        // Sable can impart a short correction while inserting the body into its physics scene.
        if (tick - sample.firstTick >= SETTLE_TICKS) {
            impactSpeed =
                    OreDepositImpactMath.brakingSpeed(
                            last.x, last.y, last.z, velocity.x, velocity.y, velocity.z);
            if (OreDepositImpactMath.isDamaging(impactSpeed)) {
                // A teleport or a pose correction is not a physical displacement in one tick.
                double maxTravel = 2.0D + Math.max(last.length(), velocity.length()) / 20.0D;
                if (!(sample.pose.position().distanceSquared(position) <= maxTravel * maxTravel)) {
                    impactSpeed = 0.0D;
                }
            }
        }
        try {
            if (!OreDepositImpactMath.isDamaging(impactSpeed)) return;

            Vec3 braking =
                    new Vec3(last.x - velocity.x, last.y - velocity.y, last.z - velocity.z)
                            .normalize();
            Vec3 localAxis = pose.transformNormalInverse(braking);
            Direction side = Direction.getNearest(localAxis.x, localAxis.y, localAxis.z);
            LevelPlot plot = body.getPlot();
            OreDepositImpactDamage.onBodyImpact(
                    level,
                    body.getUniqueId(),
                    impactSpeed,
                    () -> OreDepositData.physicalVeins(level, plotChunks(plot)),
                    veins -> wallContacts(level, plot, sample.pose, pose, side, braking, veins));
        } finally {
            last.set(velocity);
            sample.pose.set(pose);
            sample.tick = tick;
        }
    }

    private static LongOpenHashSet wallContacts(
            ServerLevel level,
            LevelPlot plot,
            Pose3dc before,
            Pose3dc after,
            Direction face,
            Vec3 braking,
            List<OreDepositData.PhysicalVein> veins) {
        LongOpenHashSet contacts = new LongOpenHashSet();
        for (var vein : veins) {
            var positions = vein.shape().iterator();
            while (positions.hasNext()) {
                long packed = positions.nextLong();
                BlockPos ore = BlockPos.of(packed);
                if (exposed(level, plot, ore.relative(face))
                        && touchesTerrain(level, ore, face, before, after, braking)) {
                    contacts.add(packed);
                }
            }
        }
        return contacts;
    }

    private static boolean exposed(ServerLevel level, LevelPlot plot, BlockPos neighbor) {
        ChunkPos pos = new ChunkPos(neighbor);
        if (!plot.contains(pos)) return true;
        LevelChunk chunk = plot.getChunk(pos);
        if (chunk == null) return true;
        BlockState state = chunk.getBlockState(neighbor);
        return state.isAir() || state.getCollisionShape(level, neighbor).isEmpty();
    }

    private static final double[][] FACE_PROBES = {
        {0.0, 0.0}, {-0.42, -0.42}, {-0.42, 0.42}, {0.42, -0.42}, {0.42, 0.42}
    };

    /**
     * Probe the actual wall at the candidate face, rather than assuming the frontmost ore of every
     * vein was hit. Center and corners cover both flat walls and short corner clips.
     */
    private static boolean touchesTerrain(
            ServerLevel level,
            BlockPos ore,
            Direction face,
            Pose3dc before,
            Pose3dc after,
            Vec3 braking) {
        Vec3 center = Vec3.atCenterOf(ore).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5D));
        for (double[] offsets : FACE_PROBES) {
            Vec3 local =
                    switch (face.getAxis()) {
                        case X -> center.add(0, offsets[0], offsets[1]);
                        case Y -> center.add(offsets[0], 0, offsets[1]);
                        case Z -> center.add(offsets[0], offsets[1], 0);
                    };
            Vec3 start = before.transformPosition(local).subtract(braking.scale(0.08D));
            Vec3 end = after.transformPosition(local).add(braking.scale(0.45D));
            // A bounce may already have moved the face away by the end-of-tick sample.
            if (end.subtract(start).dot(braking) < 0.30D) end = start.add(braking.scale(0.30D));
            if (hitsLoadedTerrain(level, start, end)) return true;
        }
        return false;
    }

    private record Probe(ServerLevel level, Vec3 start, Vec3 end) {}

    private static boolean hitsLoadedTerrain(ServerLevel level, Vec3 start, Vec3 end) {
        return BlockGetter.traverseBlocks(
                start,
                end,
                new Probe(level, start, end),
                (probe, pos) -> {
                    var chunk =
                            probe.level()
                                    .getChunkSource()
                                    .getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                    if (chunk == null) return null;
                    BlockState state = chunk.getBlockState(pos);
                    if (state.isAir()) return null;
                    return state.getCollisionShape(probe.level(), pos)
                                            .clip(probe.start(), probe.end(), pos)
                                    != null
                            ? Boolean.TRUE
                            : null;
                },
                probe -> Boolean.FALSE);
    }

    private static List<LevelChunk> plotChunks(LevelPlot plot) {
        return plot.getLoadedChunks().stream()
                .map(PlotChunkHolder::getChunk)
                .filter(Objects::nonNull)
                .toList();
    }
}
