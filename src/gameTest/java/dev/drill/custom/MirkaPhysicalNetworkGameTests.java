package dev.drill.custom;

import dev.OresAndDrillsMod;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Physical network regressions imported from the independent audit. Each test lives in its own
 * batch because the stock and custom multi-block bodies extend outside the 1x1 empty template.
 * Optional-mod bodies live in separate support classes so the baseline server never resolves absent
 * mod classes; a missing dependency is logged, while an installed one always runs the unweakened
 * assertions.
 */
@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MirkaPhysicalNetworkGameTests {
    private static final String MI_SUPPORT = "dev.drill.custom.MirkaMIPhysicalNetworkTestSupport";
    private static final String MEKANISM_SUPPORT =
            "dev.drill.custom.MirkaMekanismPhysicalNetworkTestSupport";
    private static final String THAUMATURGE_SUPPORT =
            "dev.drill.custom.MirkaThaumaturgePhysicalNetworkTestSupport";
    private static final String ENDERIO_SUPPORT = "dev.drill.custom.MirkaKubeEnderIOTestSupport";

    private MirkaPhysicalNetworkGameTests() {}

    private static boolean requireMods(
            GameTestHelper helper, String testName, String... requiredMods) {
        List<String> missing = new ArrayList<>();
        for (String mod : requiredMods) {
            if (!ModList.get().isLoaded(mod)) missing.add(mod);
        }
        if (missing.isEmpty()) return true;
        OresAndDrillsMod.LOGGER.info(
                "Physical network test {} skipped: missing optional mods {}", testName, missing);
        helper.succeed();
        return false;
    }

    private static void runSupport(String className, String method, GameTestHelper helper) {
        try {
            Class.forName(className).getMethod(method, GameTestHelper.class).invoke(null, helper);
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new RuntimeException(cause);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(
                    "Optional physical test support failed: " + className, exception);
        }
    }

    @GameTest(
            template = "empty",
            batch = "miSteamPipeFeedsDrillAndReturnsWater",
            timeoutTicks = 300)
    public static void miSteamPipeFeedsDrillAndReturnsWater(GameTestHelper helper) {
        if (!requireMods(
                helper, "miSteamPipeFeedsDrillAndReturnsWater", "modern_industrialization")) return;
        runSupport(MI_SUPPORT, "miSteamPipeFeedsDrillAndReturnsWater", helper);
    }

    @GameTest(template = "empty", batch = "miCableFeedsNativeEuDrill", timeoutTicks = 300)
    public static void miCableFeedsNativeEuDrill(GameTestHelper helper) {
        if (!requireMods(helper, "miCableFeedsNativeEuDrill", "modern_industrialization")) return;
        runSupport(MI_SUPPORT, "miCableFeedsNativeEuDrill", helper);
    }

    @GameTest(template = "empty", batch = "miCableFeedsStockElectricDrill", timeoutTicks = 300)
    public static void miCableFeedsStockElectricDrill(GameTestHelper helper) {
        if (!requireMods(helper, "miCableFeedsStockElectricDrill", "modern_industrialization"))
            return;
        runSupport(MI_SUPPORT, "miCableFeedsStockElectricDrill", helper);
    }

    @GameTest(template = "empty", batch = "mekanismTubesFeedAndDrainChemicals", timeoutTicks = 300)
    public static void mekanismTubesFeedAndDrainChemicals(GameTestHelper helper) {
        if (!requireMods(helper, "mekanismTubesFeedAndDrainChemicals", "mekanism")) return;
        runSupport(MEKANISM_SUPPORT, "mekanismTubesFeedAndDrainChemicals", helper);
    }

    @GameTest(
            template = "empty",
            batch = "thaumaturgeTubesFeedAndDrainEssentia",
            timeoutTicks = 300)
    public static void thaumaturgeTubesFeedAndDrainEssentia(GameTestHelper helper) {
        if (!requireMods(helper, "thaumaturgeTubesFeedAndDrainEssentia", "thaumaturge")) return;
        runSupport(THAUMATURGE_SUPPORT, "thaumaturgeTubesFeedAndDrainEssentia", helper);
    }

    @GameTest(template = "empty", batch = "kubeEnderIoEnergyConduit", timeoutTicks = 240)
    public static void kubeEnderIoEnergyConduit(GameTestHelper helper) {
        if (!requireMods(helper, "kubeEnderIoEnergyConduit", "enderio", "kubejs", "kubejs_enderio"))
            return;
        runSupport(ENDERIO_SUPPORT, "runEnergyScenario", helper);
    }

    @GameTest(template = "empty", batch = "kubeEnderIoItemConduit", timeoutTicks = 240)
    public static void kubeEnderIoItemConduit(GameTestHelper helper) {
        if (!requireMods(helper, "kubeEnderIoItemConduit", "enderio", "kubejs", "kubejs_enderio"))
            return;
        runSupport(ENDERIO_SUPPORT, "runItemScenario", helper);
    }

    @GameTest(template = "empty", batch = "kubeEnderIoFluidConduit", timeoutTicks = 240)
    public static void kubeEnderIoFluidConduit(GameTestHelper helper) {
        if (!requireMods(helper, "kubeEnderIoFluidConduit", "enderio", "kubejs", "kubejs_enderio"))
            return;
        runSupport(ENDERIO_SUPPORT, "runFluidScenario", helper);
    }

    @GameTest(template = "empty", batch = "mekanismSteamTubeFeedsDrill", timeoutTicks = 300)
    public static void mekanismSteamTubeFeedsDrill(GameTestHelper helper) {
        if (!requireMods(helper, "mekanismSteamTubeFeedsDrill", "mekanism")) return;
        runSupport(MEKANISM_SUPPORT, "mekanismSteamTubeFeedsDrill", helper);
    }

    @GameTest(template = "empty", batch = "miStockFluidPipe", timeoutTicks = 300)
    public static void miStockFluidPipe(GameTestHelper helper) {
        if (!requireMods(helper, "miStockFluidPipe", "modern_industrialization")) return;
        runSupport(MI_SUPPORT, "miStockFluidPipe", helper);
    }
}
