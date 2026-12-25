package dev.world.level.levelgen;

import dev.OresAndDrillsMod;
import dev.config.OreVeinSizes;
import dev.registry.ModAttachments;
import dev.registry.ModBlockTags;
import dev.registry.ModBlocks;
import dev.registry.ModWorldgen;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OreVeinSizeGenerationGameTests {
    private static final int HALF_EXTENT = 8;
    private static final ResourceLocation ANCIENT_DEBRIS =
            ResourceLocation.withDefaultNamespace("ancient_debris");

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void disabledIronOreDoesNotPlaceVanillaLikeVein(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var generator = level.getChunkSource().getGenerator();
        BlockPos origin = helper.absolutePos(new BlockPos(24, 20, 24));
        fillStone(level, origin);
        var target =
                OreConfiguration.target(
                        new TagMatchTest(net.minecraft.tags.BlockTags.STONE_ORE_REPLACEABLES),
                        Blocks.IRON_ORE.defaultBlockState());
        var vein =
                new OreDepositFeature.OreVein(
                        14, 0.0F, true, "vein_size_generation_test", List.of());
        var config =
                new OreDepositFeature.Configuration(
                        List.of(target),
                        OreDepositFeature.TIER_TINY,
                        1.0F,
                        1.0F,
                        1.0F,
                        1.0F,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(vein));
        var feature = ModWorldgen.ORE_DEPOSIT_FEATURE.get();
        List<String> previous = OreVeinSizes.encoded();
        try {
            OreVeinSizes.setOverrides(List.of("minecraft:iron_ore|0"));
            for (long seed = 1; seed <= 16; seed++) {
                helper.assertFalse(
                        feature.place(
                                new FeaturePlaceContext<>(
                                        Optional.empty(),
                                        level,
                                        generator,
                                        RandomSource.create(seed),
                                        origin,
                                        config)),
                        "Disabled iron ore still placed a vanilla-like vein with seed " + seed);
            }
            helper.assertTrue(
                    countDepositBlocks(level, origin) == 0,
                    "Disabled iron ore wrote deposit blocks into the test area");

            OreVeinSizes.setOverrides(List.of());
            boolean placed = false;
            for (long seed = 1; seed <= 32 && !placed; seed++) {
                placed =
                        feature.place(
                                new FeaturePlaceContext<>(
                                        Optional.empty(),
                                        level,
                                        generator,
                                        RandomSource.create(seed),
                                        origin,
                                        config));
            }
            helper.assertTrue(
                    placed && countDepositBlocks(level, origin) > 0,
                    "Allowed iron ore did not place a vanilla-like vein");
        } finally {
            OreVeinSizes.setOverrides(previous);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void ancientDebrisDefaultMasksRejectForcedMediumAndLarge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var generator = level.getChunkSource().getGenerator();
        BlockPos origin = helper.absolutePos(new BlockPos(24, 20, 24));
        fillStone(level, origin);
        ResourceLocation biome = level.getBiome(origin).unwrapKey().orElseThrow().location();
        var target =
                OreConfiguration.target(
                        new TagMatchTest(ModBlockTags.STONES),
                        Blocks.ANCIENT_DEBRIS.defaultBlockState());
        var feature = ModWorldgen.ORE_DEPOSIT_FEATURE.get();
        List<String> previous = OreVeinSizes.encoded();
        try {
            for (List<String> mask :
                    List.of(
                            List.<String>of(),
                            List.of("minecraft:ancient_debris|3"),
                            List.of("minecraft:ancient_debris|0"))) {
                OreVeinSizes.setOverrides(mask);
                for (int tier :
                        new int[] {OreDepositFeature.TIER_MEDIUM, OreDepositFeature.TIER_LARGE}) {
                    var settings =
                            new OreDepositFeature.DataDrivenSettings(
                                    List.of(level.dimension().location().toString()),
                                    -64,
                                    320,
                                    OreDepositFeature.PlacementMode.UNDERGROUND,
                                    true,
                                    1.0D,
                                    0,
                                    4242L,
                                    1.0F,
                                    1.0F,
                                    1);
                    var config =
                            new OreDepositFeature.Configuration(
                                    List.of(target),
                                    tier,
                                    1.0F,
                                    1.0F,
                                    1.0F,
                                    1.0F,
                                    Optional.of(biome),
                                    Optional.of(settings));
                    helper.assertFalse(
                            OreDepositFeature.allowsOre(Blocks.ANCIENT_DEBRIS, tier),
                            "Ancient debris Medium/Large allowed by " + mask);
                    helper.assertFalse(
                            feature.place(
                                    new FeaturePlaceContext<>(
                                            Optional.empty(),
                                            level,
                                            generator,
                                            RandomSource.create(1L),
                                            origin,
                                            config)),
                            "Ancient debris placed disabled forced tier " + tier + " with " + mask);
                }
            }
            helper.assertTrue(
                    countDepositBlocks(level, origin) == 0,
                    "Ancient debris Medium/Large wrote deposit blocks into the test area");
        } finally {
            OreVeinSizes.setOverrides(previous);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void explicitAncientDebrisMediumAndLargeApplyToNewDeposits(
            GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(24, 20, 24));
        // Forced plans are drained per chunk; keep all three fixture cells in one loaded chunk
        // regardless of where the GameTest grid places the batch.
        BlockPos origin = base.offset(sameChunkNudge(base.getX()), 0, sameChunkNudge(base.getZ()));
        fillStone(level, origin);
        var medium =
                ancientDebrisPlan(
                        origin,
                        OreDepositTier.MEDIUM,
                        SeedMixer.mix(origin.asLong() ^ 0x4d454449554dL));
        var large =
                ancientDebrisPlan(
                        origin.offset(0, 4, 0),
                        OreDepositTier.LARGE,
                        SeedMixer.mix(origin.asLong() ^ 0x4c41524745L));
        var index = ConfirmedDepositIndex.get(level);
        ChunkPos chunk = new ChunkPos(origin);
        List<String> previous = OreVeinSizes.encoded();
        try {
            OreVeinSizes.setOverrides(List.of());
            helper.assertTrue(
                    index.registerForcedPlan(medium) && index.registerForcedPlan(large),
                    "Could not register ancient debris fixture plans");
            OreDepositFeature.placePendingForcedSlices(level, chunk);
            helper.assertTrue(
                    countDepositBlocks(level, origin) == 0,
                    "Default ancient debris sizes placed Medium/Large deposits");
            helper.assertTrue(
                    OreDepositFeature.allowsOre(
                                            Blocks.ANCIENT_DEBRIS, OreDepositFeature.TIER_MEDIUM)
                                    == false
                            && OreDepositFeature.allowsOre(
                                            Blocks.ANCIENT_DEBRIS, OreDepositFeature.TIER_LARGE)
                                    == false,
                    "Default ancient debris sizes allowed Medium/Large ore targets");

            OreVeinSizes.setOverrides(List.of("minecraft:ancient_debris|12"));
            helper.assertTrue(
                    OreDepositFeature.allowsOre(
                                    Blocks.ANCIENT_DEBRIS, OreDepositFeature.TIER_MEDIUM)
                            && OreDepositFeature.allowsOre(
                                    Blocks.ANCIENT_DEBRIS, OreDepositFeature.TIER_LARGE),
                    "Explicit Medium/Large override was not applied to ore targets");
            OreDepositFeature.placePendingForcedSlices(level, chunk);
            for (var plan : List.of(medium, large)) {
                int reserve = 0;
                for (var cell : plan.cells()) {
                    BlockPos pos = plan.candidate().center().offset(cell.x(), cell.y(), cell.z());
                    helper.assertTrue(
                            level.getBlockState(pos).is(ModBlocks.ORE_DEPOSIT.get()),
                            "Explicit "
                                    + plan.candidate().tier()
                                    + " ancient debris deposit did not place at "
                                    + pos);
                    var entry = level.getChunkAt(pos).getData(ModAttachments.ORE_DEPOSITS).get(pos);
                    helper.assertTrue(
                            entry != null && entry.remainingOre() > 0,
                            "Placed ancient debris deposit lost its stored reserve");
                    reserve += entry.remainingOre();
                }
                helper.assertTrue(
                        reserve == java.util.Arrays.stream(plan.amounts()).sum(),
                        "Placed ancient debris deposit changed its reserve");
            }
        } finally {
            index.removeForcedPlan(medium.candidate().depositId());
            index.removeForcedPlan(large.candidate().depositId());
            OreVeinSizes.setOverrides(previous);
        }
        helper.succeed();
    }

    private static int sameChunkNudge(int coordinate) {
        int local = Math.floorMod(coordinate, 16);
        return local <= 1 ? 4 : local >= 15 ? -4 : 0;
    }

    private static OreDepositFeature.CompactPlan ancientDebrisPlan(
            BlockPos center, OreDepositTier tier, long id) {
        var target =
                OreConfiguration.target(
                        new TagMatchTest(ModBlockTags.STONES),
                        Blocks.ANCIENT_DEBRIS.defaultBlockState());
        List<CompactDepositGeometry.Cell> cells =
                List.of(
                        new CompactDepositGeometry.Cell(-1, 0, 0, 1),
                        new CompactDepositGeometry.Cell(0, 0, 0, 1),
                        new CompactDepositGeometry.Cell(1, 0, 0, 1));
        long seed = SeedMixer.mix(id ^ center.asLong());
        var candidate =
                new DepositCandidate(
                        id,
                        ANCIENT_DEBRIS,
                        tier,
                        center,
                        1,
                        1,
                        1,
                        seed,
                        null,
                        cells.size(),
                        center.getX() >> 4,
                        center.getZ() >> 4);
        return new OreDepositFeature.CompactPlan(
                candidate, cells, List.of(target, target, target), new int[] {500, 500, 500});
    }

    private static int countDepositBlocks(ServerLevel level, BlockPos origin) {
        Block deposit = ModBlocks.ORE_DEPOSIT.get();
        int count = 0;
        for (BlockPos pos :
                BlockPos.betweenClosed(
                        origin.offset(-HALF_EXTENT, -HALF_EXTENT, -HALF_EXTENT),
                        origin.offset(HALF_EXTENT, HALF_EXTENT, HALF_EXTENT))) {
            if (level.getBlockState(pos).is(deposit)) {
                count++;
            }
        }
        return count;
    }

    private static void fillStone(ServerLevel level, BlockPos origin) {
        BlockPos.betweenClosed(
                        origin.offset(-HALF_EXTENT, -HALF_EXTENT, -HALF_EXTENT),
                        origin.offset(HALF_EXTENT, HALF_EXTENT, HALF_EXTENT))
                .forEach(
                        pos ->
                                level.setBlock(
                                        pos,
                                        Blocks.STONE.defaultBlockState(),
                                        Block.UPDATE_CLIENTS));
    }
}
