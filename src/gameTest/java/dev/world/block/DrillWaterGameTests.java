package dev.world.block;

import dev.OresAndDrillsMod;
import dev.registry.ModBlocks;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DrillWaterGameTests {
    private DrillWaterGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void flowingWaterDoesNotDismantleBurnerDrill(GameTestHelper helper) {
        var world = helper.getLevel();
        var drill = ModBlocks.BURNER_MINING_DRILL.get();
        var structure = ModBlocks.BURNER_STRUCTURE;
        var origin = helper.absolutePos(new BlockPos(2, 8, 2));
        var facing = Direction.NORTH;
        var cells = structure.positions(origin, facing);
        for (BlockPos cell : cells) {
            world.setBlock(cell, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            if (!cells.contains(cell.below()))
                world.setBlock(cell.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        }
        world.setBlock(
                origin,
                drill.defaultBlockState().setValue(AbstractDrillBlock.FACING, facing),
                Block.UPDATE_ALL);
        structure.placeParts(world, origin, facing);
        helper.assertTrue(structure.isComplete(world, origin, facing), "Fixture incomplete");
        var sources = new ArrayList<BlockPos>();
        for (BlockPos cell : cells) {
            var housing = world.getBlockState(cell);
            helper.assertTrue(!housing.canBeReplaced(Fluids.WATER), "Bucket can replace " + cell);
            if (!cells.contains(cell.above())) {
                BlockPos source = cell.above();
                world.setBlock(source, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
                world.scheduleTick(source, Fluids.WATER, 1);
                sources.add(source);
            }
        }
        helper.runAfterDelay(
                20,
                () -> {
                    helper.assertTrue(
                            structure.isComplete(world, origin, facing),
                            "Water dismantled the drill");
                    for (BlockPos cell : cells)
                        helper.assertTrue(
                                world.getFluidState(cell).isEmpty(),
                                "Dry housing flooded at " + cell);
                    for (BlockPos source : sources)
                        world.setBlock(source, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    BlockPos part =
                            cells.stream().filter(p -> !p.equals(origin)).findFirst().orElseThrow();
                    world.destroyBlock(part, false);
                    helper.assertTrue(
                            world.getBlockState(origin).isAir(),
                            "Intentional disassembly no longer works");
                    helper.succeed();
                });
    }
}
