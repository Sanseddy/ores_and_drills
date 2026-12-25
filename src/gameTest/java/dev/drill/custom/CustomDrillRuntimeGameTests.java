package dev.drill.custom;

import dev.OresAndDrillsMod;
import dev.registry.ModBlocks;
import dev.world.level.levelgen.OreDepositData;
import dev.world.level.levelgen.OreDepositOrePalette;
import dev.world.level.levelgen.OreDepositStonePalette;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CustomDrillRuntimeGameTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void customSteamUsesIndependentPortsAndBackpressure(GameTestHelper h) {
        var world = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 4, 2));
        var state =
                ModBlocks.CUSTOM_DRILL
                        .get()
                        .defaultBlockState()
                        .setValue(CustomDrillBlocks.FACING, Direction.NORTH);
        world.setBlock(pos, state, 3);
        var drill = (CustomDrillEntity) world.getBlockEntity(pos);
        var profile =
                CustomDrillProfiles.get(ResourceLocation.parse("ores_and_drills:runtime_test"));
        h.assertTrue(profile != null && drill != null, "Runtime test profile was not loaded");
        drill.install(profile);
        world.invalidateCapabilities(pos);
        var steam = world.getCapability(Capabilities.FluidHandler.BLOCK, pos, Direction.SOUTH);
        var coolant = world.getCapability(Capabilities.FluidHandler.BLOCK, pos, Direction.WEST);
        var liquidOut = world.getCapability(Capabilities.FluidHandler.BLOCK, pos, Direction.UP);
        var cargo = world.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.EAST);
        h.assertTrue(
                steam != null
                        && coolant != null
                        && liquidOut != null
                        && cargo != null
                        && world.getCapability(
                                        Capabilities.EnergyStorage.BLOCK, pos, Direction.NORTH)
                                == null,
                "The named directional ports did not expose their exact capabilities");
        h.assertTrue(
                steam.fill(new FluidStack(Fluids.LAVA, 50), FluidAction.EXECUTE) == 0
                        && steam.fill(new FluidStack(Fluids.WATER, 100), FluidAction.EXECUTE) == 100
                        && coolant.fill(new FluidStack(Fluids.LAVA, 100), FluidAction.EXECUTE)
                                == 100
                        && liquidOut.fill(new FluidStack(Fluids.WATER, 50), FluidAction.EXECUTE)
                                == 0,
                "A fluid filter or output-only capability accepted a forbidden insert");
        h.assertTrue(
                drill.modules().insertItem(0, new ItemStack(Items.AMETHYST_SHARD), false).isEmpty()
                        && !drill.modules().isItemValid(0, new ItemStack(Items.STICK)),
                "Custom module was not installed or an unrelated item was accepted");
        BlockPos ore = pos.below(2);
        world.setBlock(ore, ModBlocks.ORE_DEPOSIT.get().defaultBlockState(), 3);
        OreDepositData.set(
                world,
                ore,
                OreDepositStonePalette.indexOf(world, Blocks.STONE),
                OreDepositOrePalette.indexOf(world, Blocks.IRON_ORE),
                20,
                0,
                0,
                2);
        CustomDrillEntity.tick(world, pos, state, drill);
        h.assertTrue(
                drill.workState().equals("redstone") && drill.fluidAmount("steam") == 100,
                "Without redstone the drill spent a resource");
        world.setBlock(pos.north(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        for (int i = 0; i < 5; i++) CustomDrillEntity.tick(world, pos, state, drill);
        h.assertTrue(
                drill.fluidAmount("steam") == 90
                        && drill.fluidAmount("coolant") == 90
                        && drill.fluidAmount("condensate") == 100
                        && cargo.getStackInSlot(0).is(Items.RAW_IRON)
                        && OreDepositData.remainingOreAt(world, ore) == 19
                        && drill.comparatorSignal() == 15,
                "One depth-limited cycle did not settle the fuel, byproduct and output together");
        for (int i = 0; i < 5; i++) CustomDrillEntity.tick(world, pos, state, drill);
        h.assertTrue(
                drill.workState().equals("byproduct")
                        && drill.fluidAmount("steam") == 90
                        && drill.fluidAmount("coolant") == 90
                        && OreDepositData.remainingOreAt(world, ore) == 19,
                "A full byproduct tank failed to stop drilling before consuming resources");
        var saved = drill.saveWithoutMetadata(world.registryAccess());
        var restored = new CustomDrillEntity(pos, state);
        restored.loadWithComponents(saved, world.registryAccess());
        h.assertTrue(
                restored.tankIds().size() == 3
                        && restored.fluidAmount("condensate") == 100
                        && restored.modules().getStackInSlot(0).is(Items.AMETHYST_SHARD)
                        && restored.debugOutput().getStackInSlot(0).is(Items.RAW_IRON),
                "Independent inventories did not survive an NBT round trip");
        h.assertTrue(
                liquidOut.drain(100, FluidAction.EXECUTE).getAmount() == 100
                        && steam.drain(100, FluidAction.EXECUTE).isEmpty(),
                "Input and output directions were interchangeable");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void customHybridRequiresAndDebitsBothResources(GameTestHelper h) {
        var world = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 4, 2));
        var state =
                ModBlocks.CUSTOM_DRILL
                        .get()
                        .defaultBlockState()
                        .setValue(CustomDrillBlocks.FACING, Direction.NORTH);
        world.setBlock(pos, state, 3);
        var drill = (CustomDrillEntity) world.getBlockEntity(pos);
        var profile =
                CustomDrillProfiles.get(
                        ResourceLocation.parse("ores_and_drills:runtime_hybrid_test"));
        h.assertTrue(profile != null && drill != null, "Hybrid fixture profile was not loaded");
        drill.install(profile);
        world.invalidateCapabilities(pos);
        var water = world.getCapability(Capabilities.FluidHandler.BLOCK, pos, Direction.WEST);
        var fe = world.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.SOUTH);
        var cargo = world.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.NORTH);
        h.assertTrue(water != null && fe != null && cargo != null, "Hybrid capabilities missing");
        BlockPos ore = pos.below(2);
        world.setBlock(ore, ModBlocks.ORE_DEPOSIT.get().defaultBlockState(), 3);
        OreDepositData.set(
                world,
                ore,
                OreDepositStonePalette.indexOf(world, Blocks.STONE),
                OreDepositOrePalette.indexOf(world, Blocks.IRON_ORE),
                20,
                0,
                0,
                2);
        water.fill(new FluidStack(Fluids.WATER, 100), FluidAction.EXECUTE);
        CustomDrillEntity.tick(world, pos, state, drill);
        h.assertTrue(
                drill.workState().equals("energy")
                        && drill.fluidAmount("water") == 100
                        && OreDepositData.remainingOreAt(world, ore) == 20,
                "No-FE stall still consumed fluid or ore");
        h.assertTrue(fe.receiveEnergy(14, false) == 14, "Hybrid FE input was rejected");
        CustomDrillEntity.tick(world, pos, state, drill);
        h.assertTrue(
                fe.getEnergyStored() == 7
                        && drill.fluidAmount("water") == 100
                        && OreDepositData.remainingOreAt(world, ore) == 20,
                "A cycle fluid was debited before completion");
        CustomDrillEntity.tick(world, pos, state, drill);
        h.assertTrue(
                fe.getEnergyStored() == 0
                        && drill.fluidAmount("water") == 90
                        && OreDepositData.remainingOreAt(world, ore) == 19
                        && cargo.getStackInSlot(0).is(Items.RAW_IRON),
                "Hybrid cycle did not debit the exact FE and fluid for one ore");
        h.succeed();
    }
}
