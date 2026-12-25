package dev.drill.custom;

import dev.world.level.levelgen.OreDepositData;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import mekanism.common.capabilities.Capabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** Loaded reflectively only when Mekanism is present. */
public final class MekanismPowerTestSupport {
    private MekanismPowerTestSupport() {}

    public static void runChemicalScenario(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_chemical_power_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        helper.assertTrue(drill != null, "Chemical power drill missing");
        var state = drill.getBlockState();
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);

        IChemicalHandler input =
                level.getCapability(Capabilities.CHEMICAL.block(), pos, Direction.SOUTH);
        IChemicalHandler output =
                level.getCapability(Capabilities.CHEMICAL.block(), pos, Direction.WEST);
        helper.assertTrue(
                input != null && output != null,
                "Chemical block capabilities were not exposed on the expected sides");
        Chemical hydrogen =
                MekanismAPI.CHEMICAL_REGISTRY.get(ResourceLocation.parse("mekanism:hydrogen"));
        Chemical oxygen =
                MekanismAPI.CHEMICAL_REGISTRY.get(ResourceLocation.parse("mekanism:oxygen"));
        helper.assertTrue(
                hydrogen != null
                        && oxygen != null
                        && hydrogen != MekanismAPI.EMPTY_CHEMICAL
                        && oxygen != MekanismAPI.EMPTY_CHEMICAL,
                "Mekanism chemical registry entries were unavailable");

        ChemicalStack remainder =
                input.insertChemical(0, new ChemicalStack(hydrogen, 6), Action.EXECUTE);
        helper.assertTrue(
                remainder.isEmpty() && input.getChemicalInTank(0).getAmount() == 6,
                "Chemical input capability did not accept hydrogen: " + input.getChemicalInTank(0));
        helper.assertTrue(
                input.extractChemical(0, 1, Action.EXECUTE).isEmpty(),
                "Chemical input capability allowed extraction");
        helper.assertTrue(
                output.insertChemical(0, new ChemicalStack(oxygen, 1), Action.EXECUTE).getAmount()
                        == 1,
                "Chemical output capability allowed external insertion");
        helper.assertTrue(
                output.extractChemical(0, 1, Action.EXECUTE).isEmpty(),
                "Chemical output was not empty before mining");
        helper.assertTrue(
                drill.applyDirectComponent(
                        new ItemStack(Items.GOLD_INGOT), helper.makeMockPlayer(GameType.SURVIVAL)),
                "Chemical fuel saver component was rejected");

        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                input.getChemicalInTank(0).getAmount() == 6
                        && output.getChemicalInTank(0).getAmount() == 1
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 1,
                "First fractional chemical tick consumed or failed to produce output: "
                        + input.getChemicalInTank(0)
                        + " -> "
                        + output.getChemicalInTank(0));
        helper.assertTrue(
                drill.saveWithoutMetadata(level.registryAccess())
                                .getCompound("FluidPowerRemainders")
                                .getInt("x:chem")
                        == 50,
                "Chemical fractional remainder was not persisted in NBT");

        // Full output must stall atomically before the next fractional debit or progress.
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                "power_output".equals(drill.workState())
                        && input.getChemicalInTank(0).getAmount() == 6
                        && output.getChemicalInTank(0).getAmount() == 1
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 1,
                "Full chemical output did not stall before spending input");
        ChemicalStack drained = output.extractChemical(0, 1, Action.EXECUTE);
        helper.assertTrue(
                !drained.isEmpty()
                        && drained.is(oxygen)
                        && drained.getAmount() == 1
                        && output.getChemicalInTank(0).isEmpty(),
                "Chemical output capability did not return the produced oxygen");

        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                input.getChemicalInTank(0).getAmount() == 5
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 2,
                "Persisted 50% remainder did not charge one full chemical unit on the next tick");
        for (int tick = 3; tick <= 9; tick++) {
            drained = output.extractChemical(0, 1, Action.EXECUTE);
            helper.assertTrue(
                    drained.is(oxygen) && drained.getAmount() == 1,
                    "Expected oxygen output after charged chemical tick " + (tick - 1));
            CustomDrillEntity.tick(level, pos, state, drill);
            helper.assertTrue(
                    drill.debugValue(CustomDrillDebugMenu.PROGRESS) == tick,
                    "Chemical progress after tick "
                            + tick
                            + " was "
                            + drill.debugValue(CustomDrillDebugMenu.PROGRESS));
        }
        helper.assertTrue(
                input.getChemicalInTank(0).getAmount() == 2
                        && output.getChemicalInTank(0).getAmount() == 1,
                "Fractional chemical consumption after nine ticks was wrong: "
                        + input.getChemicalInTank(0));
        helper.assertTrue(
                output.extractChemical(0, 1, Action.EXECUTE).getAmount() == 1,
                "Could not drain chemical output before completion");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                input.getChemicalInTank(0).getAmount() == 1
                        && output.getChemicalInTank(0).getAmount() == 1
                        && OreDepositData.remainingOreAt(level, ore) == 29
                        && drill.debugOutput().getStackInSlot(0).is(Items.RAW_IRON),
                "Fractional chemical payments did not complete the cycle atomically");

        var saved = drill.saveWithoutMetadata(level.registryAccess());
        CustomDrillEntity restored = new CustomDrillEntity(pos, state);
        restored.loadWithComponents(saved, level.registryAccess());
        restored.setLevel(level);
        Object restoredIn =
                restored.externalCapabilityAt(
                        state, Direction.SOUTH, CustomDrillExternal.Kind.CHEMICAL);
        Object restoredOut =
                restored.externalCapabilityAt(
                        state, Direction.WEST, CustomDrillExternal.Kind.CHEMICAL);
        helper.assertTrue(
                restoredIn instanceof IChemicalHandler in
                        && restoredOut instanceof IChemicalHandler out
                        && in.getChemicalInTank(0).is(hydrogen)
                        && in.getChemicalInTank(0).getAmount() == 1
                        && out.getChemicalInTank(0).is(oxygen)
                        && out.getChemicalInTank(0).getAmount() == 1,
                "Chemical external tanks did not persist through NBT");
        helper.succeed();
    }
}
