package dev.drill.custom;

import dev.OresAndDrillsMod;
import dev.world.level.levelgen.OreDepositData;
import java.lang.reflect.InvocationTargetException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CustomDrillEssentiaConduitGameTests {
    private static final String PROFILE = "ores_and_drills:runtime_essentia_power_test";
    private static final String THAUMATURGE_SUPPORT =
            "dev.drill.custom.ThaumaturgeEssentiaConduitTestSupport";

    private CustomDrillEssentiaConduitGameTests() {}

    private static boolean requireThaumaturge(GameTestHelper helper, String testName) {
        if (ModList.get().isLoaded("thaumaturge")) return true;
        OresAndDrillsMod.LOGGER.info(
                "Essentia conduit test {} skipped: Thaumaturge is not installed", testName);
        helper.succeed();
        return false;
    }

    private static void runSupport(String method, GameTestHelper helper) {
        try {
            Class.forName(THAUMATURGE_SUPPORT)
                    .getMethod(method, GameTestHelper.class)
                    .invoke(null, helper);
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new RuntimeException(cause);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Thaumaturge conduit test support failed", exception);
        }
    }

    @GameTest(template = "empty", batch = "essentiaConduitSidesSimulation", timeoutTicks = 120)
    public static void conduitCapabilitiesRespectSidesSimulationFiltersAndFill(
            GameTestHelper helper) {
        if (!requireThaumaturge(helper, "conduitCapabilitiesRespectSidesSimulationFiltersAndFill"))
            return;
        runSupport("conduitCapabilitiesRespectSidesSimulationFiltersAndFill", helper);
    }

    @GameTest(template = "empty", batch = "essentiaConduitBackpressure", timeoutTicks = 160)
    public static void conduitOutputStallsWhenFullAndResumesAfterDrain(GameTestHelper helper) {
        if (!requireThaumaturge(helper, "conduitOutputStallsWhenFullAndResumesAfterDrain")) return;
        runSupport("conduitOutputStallsWhenFullAndResumesAfterDrain", helper);
    }

    @GameTest(template = "empty", batch = "essentiaConduitPersistence", timeoutTicks = 160)
    public static void essentiaTanksAndConduitPersistAcrossNbtAndReload(GameTestHelper helper) {
        if (!requireThaumaturge(helper, "essentiaTanksAndConduitPersistAcrossNbtAndReload")) return;
        runSupport("essentiaTanksAndConduitPersistAcrossNbtAndReload", helper);
    }

    @GameTest(template = "empty", batch = "essentiaConduitAbsent", timeoutTicks = 80)
    public static void essentiaConduitPathsStayDisabledWithoutThaumaturge(GameTestHelper helper) {
        boolean installed = ModList.get().isLoaded("thaumaturge");
        helper.assertTrue(
                CustomDrillExternal.available(CustomDrillExternal.Kind.ESSENTIA) == installed,
                "Essentia adapter availability did not follow the mod list");
        helper.assertTrue(
                CustomDrillExternal.visAvailable() == installed,
                "Vis adapter availability did not follow the mod list");
        boolean optionalClassPresent;
        try {
            Class.forName("com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities");
            optionalClassPresent = true;
        } catch (ClassNotFoundException ignored) {
            optionalClassPresent = false;
        }
        helper.assertTrue(
                optionalClassPresent == installed,
                "Thaumaturge capability class presence did not follow the mod list");
        if (installed) {
            helper.succeed();
            return;
        }
        BlockPos pos = CustomDrillPowerGameTests.placeDrill(helper, PROFILE);
        CustomDrillEntity drill = (CustomDrillEntity) helper.getLevel().getBlockEntity(pos);
        helper.assertTrue(drill != null, "Essentia absence fixture drill missing");
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(helper.getLevel(), ore, 30);
        helper.assertTrue(
                drill.externalCapabilityAt(
                                drill.getBlockState(),
                                Direction.SOUTH,
                                CustomDrillExternal.Kind.ESSENTIA)
                        == null,
                "Unavailable essentia tank exposed a capability without Thaumaturge");
        CustomDrillEntity.tick(helper.getLevel(), pos, drill.getBlockState(), drill);
        helper.assertTrue(
                "essentia".equals(drill.workState())
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 0
                        && OreDepositData.remainingOreAt(helper.getLevel(), ore) == 30,
                "Essentia source ran without Thaumaturge");
        helper.succeed();
    }
}
