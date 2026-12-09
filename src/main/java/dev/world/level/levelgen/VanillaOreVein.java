package dev.world.level.levelgen;

import dev.registry.ModBlockTags;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;

/**
 * Builds TINY/SMALL deposit veins with Minecraft's own {@link Feature#ORE}. Its geometry and
 * placement checks stay intact. The optional tagged-stone target extends the source rules without
 * retrying rejected exposure checks. Section writes are captured so the caller can turn the
 * positions into deposit blocks.
 */
public final class VanillaOreVein {
    private static final TagMatchTest STONE_RULE = new TagMatchTest(ModBlockTags.STONES);
    private static final ThreadLocal<Capture> CAPTURE = new ThreadLocal<>();

    private VanillaOreVein() {}

    /**
     * Runs one vanilla ore attempt at {@code origin} and returns the positions it would have
     * filled, in vanilla order, each with the target that accepted it. Nothing is written to the
     * world.
     *
     * <p>The attempt is refused (empty result, {@code random} untouched) when the vein's footprint
     * leaves the decoration region's generated area. Vanilla only calls the feature with an origin
     * in the decorated chunk, so its footprint never does; mods hooking {@code OreFeature.place}
     * (Cataclysm's structure exclusion asks the origin chunk for its structure references) rely on
     * that, and the feature itself would read empty heightmaps and air from chunks whose terrain
     * does not exist yet.
     */
    static List<OreDepositFeature.DepositPosition> collect(
            WorldGenLevel level,
            ChunkGenerator generator,
            RandomSource random,
            BlockPos origin,
            OreConfiguration config) {
        return collect(level, generator, random, origin, config, false);
    }

    static List<OreDepositFeature.DepositPosition> collect(
            WorldGenLevel level,
            ChunkGenerator generator,
            RandomSource random,
            BlockPos origin,
            OreConfiguration config,
            boolean allowTaggedStoneFallback) {
        if (!fitsGeneratedArea(level, origin, config.size)) {
            return List.of();
        }
        OreConfiguration.TargetBlockState fallback = null;
        OreConfiguration actual = config;
        if (allowTaggedStoneFallback && !config.targetStates.isEmpty()) {
            fallback = OreConfiguration.target(STONE_RULE, config.targetStates.getFirst().state);
            List<OreConfiguration.TargetBlockState> targets = new ArrayList<>(config.targetStates);
            targets.add(fallback);
            actual = new OreConfiguration(targets, config.size, config.discardChanceOnAirExposure);
        }
        Capture previous = CAPTURE.get();
        Capture capture = new Capture(actual, fallback);
        CAPTURE.set(capture);
        try {
            Feature.ORE.place(
                    new FeaturePlaceContext<>(
                            Optional.empty(), level, generator, random, origin, actual));
        } finally {
            if (previous == null) {
                CAPTURE.remove();
            } else {
                CAPTURE.set(previous);
            }
        }

        List<OreDepositFeature.DepositPosition> positions = new ArrayList<>(capture.blocks.size());
        for (Captured entry : capture.blocks) {
            for (OreConfiguration.TargetBlockState target : config.targetStates) {
                if (target.state == entry.state()) {
                    positions.add(new OreDepositFeature.DepositPosition(entry.pos(), target));
                    break;
                }
            }
        }
        return positions;
    }

    /** Whether a vein of {@code size} at {@code origin} reads and writes only generated terrain. */
    static boolean fitsGeneratedArea(WorldGenLevel level, BlockPos origin, int size) {
        GenerationWriteBounds area = WorldgenReadArea.of(level);
        return area == null
                || area.containsSquare(
                        origin.getX(), origin.getZ(), OreFeatureFootprint.horizontalReach(size));
    }

    /**
     * Called by {@code OreFeatureMixin} in place of {@code LevelChunkSection.setBlockState}.
     *
     * @return {@code true} when the write was captured and must not reach the chunk section
     */
    public static boolean capture(BlockPos pos, BlockState state) {
        Capture capture = CAPTURE.get();
        if (capture == null) {
            return false;
        }
        capture.blocks.add(new Captured(pos.immutable(), state));
        return true;
    }

    /**
     * A native predicate match owns the block even when the subsequent exposure check fails.
     * Without this distinction the appended fallback would give that block a second air roll.
     */
    public static boolean checkedHost(
            OreConfiguration config,
            OreConfiguration.TargetBlockState target,
            BlockPos pos,
            BlockState host,
            boolean matches) {
        Capture capture = CAPTURE.get();
        if (capture == null || capture.config != config || capture.fallback == null) {
            return matches;
        }
        long key = pos.asLong();
        if (!capture.hasPosition || capture.position != key) {
            capture.hasPosition = true;
            capture.position = key;
            capture.matchedSource = false;
        }
        if (target == capture.fallback) {
            return matches && !capture.matchedSource && host.getFluidState().isEmpty();
        }
        capture.matchedSource |= matches;
        return matches;
    }

    private static final class Capture {
        final OreConfiguration config;
        final OreConfiguration.TargetBlockState fallback;
        final List<Captured> blocks = new ArrayList<>();
        boolean hasPosition;
        long position;
        boolean matchedSource;

        Capture(OreConfiguration config, OreConfiguration.TargetBlockState fallback) {
            this.config = config;
            this.fallback = fallback;
        }
    }

    private record Captured(BlockPos pos, BlockState state) {}
}
