package dev.world.level.levelgen;

import dev.OresAndDrillsMod;
import dev.config.OreVeinSizes;
import dev.registry.ModBlocks;
import dev.registry.ModWorldgen;
import dev.registry.ModBlockTags;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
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
                new OreDepositFeature.OreVein(14, 0.0F, true, "vein_size_generation_test", List.of());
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
    public static void ancientDebrisForcedMediumAndLargeNeverPlace(GameTestHelper helper) {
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
                    List.of(List.<String>of(), List.of("minecraft:ancient_debris|15"))) {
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
                            feature.place(
                                    new FeaturePlaceContext<>(
                                            Optional.empty(),
                                            level,
                                            generator,
                                            RandomSource.create(1L),
                                            origin,
                                            config)),
                            "Ancient debris placed forbidden forced tier " + tier + " with " + mask);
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
