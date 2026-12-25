package dev.drill.custom;

import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import dev.OresAndDrillsMod;
import dev.world.level.levelgen.OreDepositData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CustomDrillAtomicAccountingGameTests {
    private CustomDrillAtomicAccountingGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void sharedInputCommitsCombinedCostWhenTankCoversBoth(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(h, "ores_and_drills:mirka_shared_input");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);
        var input = drill.fluidAt(drill.getBlockState(), Direction.SOUTH);
        h.assertTrue(
                input != null
                        && input.fill(
                                        new FluidStack(Fluids.LAVA, 10),
                                        IFluidHandler.FluidAction.EXECUTE)
                                == 10,
                "Could not fill the shared input tank");
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        h.assertTrue(
                OreDepositData.remainingOreAt(level, ore) == 29
                        && drill.fluidAmount("fuel") == 0
                        && drill.debugOutput().getStackInSlot(0).is(Items.RAW_IRON),
                "A fully funded shared input did not commit both the resource and power costs: "
                        + "ore="
                        + OreDepositData.remainingOreAt(level, ore)
                        + " fuel="
                        + drill.fluidAmount("fuel"));
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void sharedOutputCommitsPowerAndByproductWhenTankFits(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        h, "ores_and_drills:runtime_shared_output_capacity_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);
        var input = drill.fluidAt(drill.getBlockState(), Direction.SOUTH);
        h.assertTrue(
                input != null
                        && input.fill(
                                        new FluidStack(Fluids.LAVA, 10),
                                        IFluidHandler.FluidAction.EXECUTE)
                                == 10,
                "Could not fill the shared fuel tank");
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        h.assertTrue(
                OreDepositData.remainingOreAt(level, ore) == 29
                        && drill.fluidAmount("fuel") == 5
                        && drill.fluidAmount("exhaust") == 6
                        && drill.debugOutput().getStackInSlot(0).is(Items.RAW_IRON),
                "A shared output tank with room for both products did not commit atomically: "
                        + "ore="
                        + OreDepositData.remainingOreAt(level, ore)
                        + " fuel="
                        + drill.fluidAmount("fuel")
                        + " exhaust="
                        + drill.fluidAmount("exhaust"));
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void combinedVisSourcesDrainOnceWhenAuraCoversTotal(GameTestHelper h) {
        if (!ModList.get().isLoaded("thaumaturge")) {
            h.succeed();
            return;
        }
        ServerLevel level = h.getLevel();
        BlockPos pos = CustomDrillPowerGameTests.placeDrill(h, "ores_and_drills:mirka_shared_vis");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);
        AuraHelper.drainVis(level, pos, 100000.0F, false);
        AuraHelper.addVis(level, pos, 1.0F);
        float before = AuraHelper.getVis(level, pos);
        h.assertTrue(before >= 0.99F, "Vis fixture did not reach the combined cost: " + before);
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        float after = AuraHelper.getVis(level, pos);
        h.assertTrue(
                OreDepositData.remainingOreAt(level, ore) == 29
                        && before - after >= 0.95F
                        && drill.debugOutput().getStackInSlot(0).is(Items.RAW_IRON),
                "A fully funded shared aura did not pay both vis sources once: "
                        + before
                        + " -> "
                        + after
                        + " ore="
                        + OreDepositData.remainingOreAt(level, ore));
        h.succeed();
    }
}
