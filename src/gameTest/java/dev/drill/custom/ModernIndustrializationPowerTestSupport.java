package dev.drill.custom;

import dev.world.level.levelgen.OreDepositData;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;

/** Loaded reflectively only when Modern Industrialization is present. */
public final class ModernIndustrializationPowerTestSupport {
    private static final String STORAGE =
            "aztech.modern_industrialization.api.energy.MIEnergyStorage";

    private ModernIndustrializationPowerTestSupport() {}

    public static void runEuScenario(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_mi_power_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        helper.assertTrue(drill != null, "EU power drill missing");
        var state = drill.getBlockState();
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);

        Object sided =
                Class.forName("aztech.modern_industrialization.api.energy.EnergyApi")
                        .getField("SIDED")
                        .get(null);
        @SuppressWarnings("unchecked")
        BlockCapability<Object, Direction> capability = (BlockCapability<Object, Direction>) sided;
        Object storage = level.getCapability(capability, pos, Direction.SOUTH);
        Class<?> storageClass = Class.forName(STORAGE);
        helper.assertTrue(
                storage != null && storageClass.isInstance(storage),
                "Modern Industrialization EU capability was not exposed");
        helper.assertTrue(
                net.minecraft.core.registries.BuiltInRegistries.FLUID.containsKey(
                                ResourceLocation.parse("modern_industrialization:steam"))
                        && net.minecraft.core.registries.BuiltInRegistries.FLUID.containsKey(
                                ResourceLocation.parse("modern_industrialization:diesel")),
                "Modern Industrialization steam/diesel standard fluids were not registered");
        helper.assertTrue(
                level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.SOUTH) == null,
                "EU port must not also expose a free FE capability");
        helper.assertTrue(
                callLong(storage, "getCapacity") == 10000L && callLong(storage, "getAmount") == 0L,
                "EU buffer capacity/initial amount was wrong");
        helper.assertTrue(
                callExtract(storage, 100L, false) == 0L,
                "EU port must not allow external extraction");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                "mi_energy".equals(drill.workState())
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 0,
                "Empty EU buffer did not stall with mi_energy");

        helper.assertTrue(
                callReceive(storage, 500L, true) == 500L && callLong(storage, "getAmount") == 0L,
                "Simulated EU receive changed the buffer or returned the wrong amount");
        helper.assertTrue(
                callReceive(storage, 500L, false) == 500L && callLong(storage, "getAmount") == 500L,
                "Real EU receive did not store energy");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                callLong(storage, "getAmount") == 400L
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 1,
                "EU tick cost was not debited from the real buffer");
        helper.assertTrue(
                callReceive(storage, 1000L, false) == 1000L
                        && callLong(storage, "getAmount") == 1400L,
                "Second EU receive failed");
        for (int tick = 2; tick <= 8; tick++) CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                callLong(storage, "getAmount") == 700L
                        && OreDepositData.remainingOreAt(level, ore) == 29
                        && drill.debugOutput().getStackInSlot(0).is(Items.RAW_IRON)
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 0,
                "EU ticks did not complete the cycle atomically: "
                        + callLong(storage, "getAmount"));

        var saved = drill.saveWithoutMetadata(level.registryAccess());
        CustomDrillEntity restored = new CustomDrillEntity(pos, state);
        restored.loadWithComponents(saved, level.registryAccess());
        restored.setLevel(level);
        Object view =
                restored.externalCapabilityAt(
                        state, Direction.SOUTH, CustomDrillExternal.Kind.MI_EU);
        helper.assertTrue(
                storageClass.isInstance(view)
                        && callLong(view, "getAmount") == 700L
                        && callLong(view, "getCapacity") == 10000L,
                "EU buffer did not persist through NBT");
        helper.succeed();
    }

    private static long callReceive(Object storage, long amount, boolean simulate)
            throws Exception {
        Class<?> cls = Class.forName(STORAGE);
        try {
            Method method = cls.getMethod("receive", long.class, boolean.class);
            return ((Number) method.invoke(storage, amount, simulate)).longValue();
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof Exception checked) throw checked;
            if (cause instanceof Error error) throw error;
            throw exception;
        }
    }

    private static long callExtract(Object storage, long amount, boolean simulate)
            throws Exception {
        try {
            Method method = Class.forName(STORAGE).getMethod("extract", long.class, boolean.class);
            return ((Number) method.invoke(storage, amount, simulate)).longValue();
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof Exception checked) throw checked;
            if (cause instanceof Error error) throw error;
            throw exception;
        }
    }

    private static long callLong(Object storage, String name) throws Exception {
        try {
            Method method = Class.forName(STORAGE).getMethod(name);
            return ((Number) method.invoke(storage)).longValue();
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof Exception checked) throw checked;
            if (cause instanceof Error error) throw error;
            throw exception;
        }
    }
}
