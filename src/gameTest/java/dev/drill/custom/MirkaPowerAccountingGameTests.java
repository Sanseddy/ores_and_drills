package dev.drill.custom;

import dev.OresAndDrillsMod;
import dev.world.level.levelgen.OreDepositData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MirkaPowerAccountingGameTests {
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void sharedInputMustCoverCombinedCosts(GameTestHelper h) {
        ServerLevel l = h.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(h, "ores_and_drills:mirka_shared_input");
        var d = (CustomDrillEntity) l.getBlockEntity(pos);
        var ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(l, ore, 30);
        var input = d.fluidAt(d.getBlockState(), Direction.SOUTH);
        h.assertTrue(
                input != null
                        && input.fill(
                                        new FluidStack(Fluids.LAVA, 5),
                                        IFluidHandler.FluidAction.EXECUTE)
                                == 5,
                "Fixture input failed");
        CustomDrillEntity.tick(l, pos, d.getBlockState(), d);
        int stock = OreDepositData.remainingOreAt(l, ore);
        h.assertTrue(
                d.fluidAmount("fuel") == 5
                        && stock == 30
                        && d.debugValue(CustomDrillDebugMenu.PROGRESS) == 0,
                "Combined fuel/resource cost was not reserved atomically: stock="
                        + stock
                        + ", fuel="
                        + d.fluidAmount("fuel"));
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void sharedOutputMustReserveCombinedCapacity(GameTestHelper h) {
        ServerLevel l = h.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(h, "ores_and_drills:mirka_shared_output");
        var d = (CustomDrillEntity) l.getBlockEntity(pos);
        var ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(l, ore, 30);
        var input = d.fluidAt(d.getBlockState(), Direction.SOUTH);
        h.assertTrue(
                input != null
                        && input.fill(
                                        new FluidStack(Fluids.LAVA, 10),
                                        IFluidHandler.FluidAction.EXECUTE)
                                == 10,
                "Fixture input failed");
        CustomDrillEntity.tick(l, pos, d.getBlockState(), d);
        int stock = OreDepositData.remainingOreAt(l, ore);
        h.assertTrue(
                d.fluidAmount("fuel") == 10 && d.fluidAmount("exhaust") == 0 && stock == 30,
                "Combined byproduct/output capacity was not reserved atomically: stock="
                        + stock
                        + ", fuel="
                        + d.fluidAmount("fuel")
                        + ", exhaust="
                        + d.fluidAmount("exhaust"));
        h.succeed();
    }
}
