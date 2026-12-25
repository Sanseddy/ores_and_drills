package dev.world.geology.exploration;

import dev.OresAndDrillsMod;
import dev.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExplorationBodyGameTests {
    @GameTest(template = "empty")
    public static void footprintAndRearInputsRotateWithTheBurner(GameTestHelper helper) {
        var world = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(2, 8, 2));
        var structure = ModBlocks.EXPLORATION_STRUCTURE;
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var item = new ItemStack(ModBlocks.EXPLORATION_DRILL_ITEM.get());
        for (Direction rear : Direction.Plane.HORIZONTAL) {
            for (int x = -1; x <= 1; x++)
                for (int z = -1; z <= 1; z++) {
                    world.setBlock(origin.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 3);
                }
            player.setYRot(rear.toYRot());
            var hit =
                    new BlockHitResult(
                            Vec3.atCenterOf(origin.below()), Direction.UP, origin.below(), false);
            var context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, item, hit);
            var state = ModBlocks.EXPLORATION_DRILL.get().getStateForPlacement(context);
            helper.assertTrue(
                    state != null
                            && state.getValue(ExplorationDrillBlock.BODY)
                            && state.getValue(ExplorationDrillBlock.FACING) == rear,
                    "Expected the burner orientation over plain stone: " + rear);
            helper.assertTrue(
                    structure
                            .positions(origin, rear)
                            .equals(ModBlocks.BURNER_STRUCTURE.positions(origin, rear)),
                    "Exploration and burner footprints differ for " + rear);
            helper.assertTrue(
                    ExplorationDrillPlacement.placeBody(
                                    world, origin, state, CollisionContext.empty())
                            && structure.isComplete(world, origin, rear),
                    "Incomplete structure " + rear);
            var drill = (ExplorationDrillBlockEntity) world.getBlockEntity(origin);
            int ports = 0;
            for (BlockPos cell : structure.positions(origin, rear)) {
                boolean socket =
                        cell.equals(structure.offset(origin, rear, 0, 0, 1))
                                || cell.equals(structure.offset(origin, rear, 1, 0, 1));
                for (Direction face : Direction.values()) {
                    var port = world.getCapability(Capabilities.EnergyStorage.BLOCK, cell, face);
                    helper.assertTrue(
                            (port != null) == (socket && face == rear),
                            "Unexpected port exposure at " + cell + " / " + face);
                    if (port != null) {
                        ports++;
                        helper.assertTrue(
                                port.receiveEnergy(17, false) == 17 && !port.canExtract(),
                                "Rear socket failed or exports FE");
                    }
                }
            }
            helper.assertTrue(
                    ports == 2 && drill.energyStored() == 34, "Sockets do not share the buffer");
            var rearLeft = structure.offset(origin, rear, 0, 0, 1);
            var oldPort = world.getCapability(Capabilities.EnergyStorage.BLOCK, rearLeft, rear);
            world.destroyBlock(rearLeft, false);
            helper.assertTrue(
                    structure.positions(origin, rear).stream().allMatch(world::isEmptyBlock),
                    "Breaking one part left shell blocks");
            helper.assertTrue(
                    oldPort.receiveEnergy(17, false) == 0, "A removed socket still accepted power");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void obstructedUpperCellPreventsWholePlacement(GameTestHelper helper) {
        var world = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(2, 8, 2));
        Direction rear = Direction.SOUTH;
        var structure = ModBlocks.EXPLORATION_STRUCTURE;
        for (BlockPos cell : structure.positions(origin, rear)) {
            world.setBlock(cell, Blocks.AIR.defaultBlockState(), 3);
            if (cell.getY() == origin.getY()) {
                world.setBlock(cell.below(), Blocks.STONE.defaultBlockState(), 3);
            }
        }
        BlockPos blocking = structure.offset(origin, rear, 0, 1, 1);
        world.setBlock(blocking, Blocks.OBSIDIAN.defaultBlockState(), 3);
        var state =
                ModBlocks.EXPLORATION_DRILL
                        .get()
                        .defaultBlockState()
                        .setValue(ExplorationDrillBlock.BODY, true)
                        .setValue(ExplorationDrillBlock.FACING, rear);
        helper.assertTrue(
                !ExplorationDrillPlacement.placeBody(world, origin, state, CollisionContext.empty())
                        && world.getBlockState(blocking).is(Blocks.OBSIDIAN)
                        && structure.positions(origin, rear).stream()
                                .filter(cell -> !cell.equals(blocking))
                                .allMatch(world::isEmptyBlock),
                "Obstructed placement was not atomic");
        helper.succeed();
    }
}
