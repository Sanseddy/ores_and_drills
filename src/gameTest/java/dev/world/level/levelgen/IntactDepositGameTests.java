package dev.world.level.levelgen;

import dev.OresAndDrillsMod;
import dev.registry.ModAttachments;
import dev.registry.ModBlockTags;
import dev.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IntactDepositGameTests {
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void wholeBodyMovesAcrossChunkEdgeAndLocateUsesItsRealBlock(
            GameTestHelper helper) {
        var level = helper.getLevel();
        var testOrigin = helper.absolutePos(BlockPos.ZERO);
        BlockPos center =
                new BlockPos((testOrigin.getX() & ~15) + 15, 70, (testOrigin.getZ() & ~15) + 8);
        var cells =
                List.of(
                        new CompactDepositGeometry.Cell(-1, 0, 0, 1),
                        new CompactDepositGeometry.Cell(0, 0, 0, 1),
                        new CompactDepositGeometry.Cell(1, 0, 0, 1));
        for (BlockPos pos :
                BlockPos.betweenClosed(center.offset(-4, -2, -3), center.offset(4, 2, 3))) {
            var chunk = level.getChunkAt(pos);
            chunk.setData(ModAttachments.INTACT_ORE_TERRAIN, true);
            level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_NONE);
        }
        BlockPos air = center;
        BlockPos caveAir = center.east();
        BlockPos water = center.west();
        level.setBlock(air, Blocks.AIR.defaultBlockState(), Block.UPDATE_NONE);
        level.setBlock(caveAir, Blocks.CAVE_AIR.defaultBlockState(), Block.UPDATE_NONE);
        level.setBlock(water, Blocks.WATER.defaultBlockState(), Block.UPDATE_NONE);
        long id = SeedMixer.mix(center.asLong() ^ 0x494e544143544754L);
        var ore = ResourceLocation.withDefaultNamespace("iron_ore");
        var target =
                OreConfiguration.target(
                        new TagMatchTest(ModBlockTags.STONES), Blocks.IRON_ORE.defaultBlockState());
        var candidate =
                new DepositCandidate(
                        id,
                        ore,
                        OreDepositTier.MEDIUM,
                        center,
                        1,
                        1,
                        1,
                        id,
                        null,
                        3,
                        center.getX() >> 4,
                        center.getZ() >> 4);
        var plan =
                new OreDepositFeature.CompactPlan(
                        candidate, cells, List.of(target, target, target), new int[] {37, 43, 59});
        helper.assertTrue(
                PendingCompactDeposits.get(level)
                        .enqueue(
                                new PendingCompactDeposits.Request(
                                        plan,
                                        List.of(target),
                                        true,
                                        null,
                                        center.getY(),
                                        center.getY(),
                                        null,
                                        0L)),
                "Could not enqueue test body");
        var pendingSearch =
                new IncrementalDepositSearch(
                        new DepositTerrainValidator(),
                        level,
                        center,
                        ore,
                        OreDepositTier.MEDIUM,
                        0);
        pendingSearch.advance(Long.MAX_VALUE, 4);
        helper.assertTrue(
                pendingSearch.result().orElseThrow().status()
                        == DepositLocateStatus.PENDING_PLACEMENT,
                "Locate should report the pending body until placement completes");
        helper.succeedWhen(
                () -> {
                    var index = ConfirmedDepositIndex.get(level);
                    var result =
                            index.recordsWithin(center, 16, ore, OreDepositTier.MEDIUM).stream()
                                    .filter(entry -> entry.depositId() == id)
                                    .findFirst()
                                    .orElse(null);
                    helper.assertTrue(result != null, "Waiting for relocated vein");
                    helper.assertTrue(
                            !result.center().equals(center),
                            "Locate returned the obstructed seed point");
                    helper.assertTrue(
                            level.getBlockState(air).is(Blocks.AIR)
                                    && level.getBlockState(caveAir).is(Blocks.CAVE_AIR)
                                    && level.getBlockState(water).is(Blocks.WATER),
                            "The vein was written into the cave or water");
                    var placed = new ArrayList<BlockPos>();
                    for (var cell : cells) {
                        BlockPos actual = result.center().offset(cell.x(), cell.y(), cell.z());
                        helper.assertTrue(
                                level.getBlockState(actual).is(ModBlocks.ORE_DEPOSIT.get()),
                                "Missing relocated cell at " + actual);
                        placed.add(actual);
                    }
                    int amount =
                            placed.stream()
                                    .mapToInt(
                                            pos ->
                                                    level.getChunkAt(pos)
                                                            .getData(ModAttachments.ORE_DEPOSITS)
                                                            .get(pos)
                                                            .remainingOre())
                                    .sum();
                    helper.assertTrue(
                            amount == 139 && result.placedBlocks() == 3,
                            "Relocating lost blocks or changed the reserve");
                    var search =
                            new IncrementalDepositSearch(
                                    new DepositTerrainValidator(),
                                    level,
                                    result.center(),
                                    ore,
                                    OreDepositTier.MEDIUM,
                                    0,
                                    true);
                    search.advance(Long.MAX_VALUE, 4);
                    helper.assertTrue(
                            search.result()
                                    .orElseThrow()
                                    .candidate()
                                    .center()
                                    .equals(result.center()),
                            "Confirmed-only Locate did not return the final position");
                    var snapshot =
                            ConfirmedDepositIndex.load(
                                    index.save(new CompoundTag(), level.registryAccess()),
                                    level.registryAccess());
                    helper.assertTrue(
                            snapshot
                                    .recordsWithin(result.center(), 0, ore, OreDepositTier.MEDIUM)
                                    .stream()
                                    .anyMatch(entry -> entry.depositId() == id),
                            "Relocated coordinate not persisted");
                });
    }
}
