package dev.drill.custom;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaStorage;
import dev.world.level.levelgen.OreDepositData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/** Loaded reflectively only when Thaumaturge is present. */
public final class ThaumaturgePowerTestSupport {
    private ThaumaturgePowerTestSupport() {}

    public static void runEssentiaScenario(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_essentia_power_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        helper.assertTrue(drill != null, "Essentia power drill missing");
        var state = drill.getBlockState();
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);
        Holder<IAspect> ignis =
                level.registryAccess()
                        .registryOrThrow(IAspect.REGISTRY_KEY)
                        .getHolderOrThrow(
                                ResourceKey.create(
                                        IAspect.REGISTRY_KEY,
                                        ResourceLocation.parse("thaumaturge:ignis")));

        IEssentiaStorage input =
                level.getCapability(EssentiaCapabilities.STORAGE, pos, Direction.SOUTH);
        IEssentiaStorage output =
                level.getCapability(EssentiaCapabilities.STORAGE, pos, Direction.WEST);
        helper.assertTrue(
                input != null && output != null,
                "Essentia block capabilities were not exposed on the expected sides");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                "essentia".equals(drill.workState())
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 0
                        && OreDepositData.remainingOreAt(level, ore) == 30,
                "Empty essentia tank did not stall before progress");
        helper.assertTrue(
                input.insert(ignis, 6, false) == 6
                        && input.amount(ignis) == 6
                        && input.contents().amountOf(ignis) == 6,
                "Essentia input capability did not accept ignis");
        helper.assertTrue(
                input.extract(ignis, 1, false) == 0,
                "Essentia input capability allowed extraction");
        helper.assertTrue(
                output.insert(ignis, 1, false) == 0 && output.extract(ignis, 1, false) == 0,
                "Essentia output capability accepted insertion or had unexpected contents");

        for (int tick = 1; tick <= 7; tick++) {
            CustomDrillEntity.tick(level, pos, state, drill);
            helper.assertTrue(
                    input.amount(ignis) == 6
                            && output.amount(ignis) == 0
                            && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == tick,
                    "Cycle essentia cost was charged or stalled before completion at tick " + tick);
        }
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                input.amount(ignis) == 4
                        && output.amount(ignis) == 1
                        && OreDepositData.remainingOreAt(level, ore) == 29
                        && drill.debugOutput()
                                .getStackInSlot(0)
                                .is(net.minecraft.world.item.Items.RAW_IRON),
                "Essentia completion did not consume two and emit one atomically");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                "power_output".equals(drill.workState())
                        && input.amount(ignis) == 4
                        && output.amount(ignis) == 1
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 0,
                "Full essentia output did not stall the next cycle before work");
        helper.assertTrue(
                output.extract(ignis, 1, false) == 1 && output.amount(ignis) == 0,
                "Essentia output capability did not extract ignis");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 1 && input.amount(ignis) == 4,
                "Draining essentia output did not resume progress");

        var saved = drill.saveWithoutMetadata(level.registryAccess());
        CustomDrillEntity restored = new CustomDrillEntity(pos, state);
        restored.loadWithComponents(saved, level.registryAccess());
        restored.setLevel(level);
        Object restoredIn =
                restored.externalCapabilityAt(
                        state, Direction.SOUTH, CustomDrillExternal.Kind.ESSENTIA);
        helper.assertTrue(
                restoredIn instanceof IEssentiaStorage storage && storage.amount(ignis) == 4,
                "Essentia tank did not persist through NBT");
        helper.succeed();
    }

    public static void runVisScenario(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_vis_power_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        helper.assertTrue(drill != null, "Vis power drill missing");
        var state = drill.getBlockState();
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);
        AuraHelper.drainVis(level, pos, 100000.0F, false);
        float empty = AuraHelper.getVis(level, pos);
        helper.assertTrue(empty < 0.5F, "Test could not drain aura vis: " + empty);
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                "vis".equals(drill.workState())
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 0
                        && OreDepositData.remainingOreAt(level, ore) == 30,
                "Vis power did not stall without aura vis");
        AuraHelper.addVis(level, pos, 5.0F);
        float before = AuraHelper.getVis(level, pos);
        helper.assertTrue(before >= 0.5F, "Test could not add aura vis: " + before);
        for (int tick = 1; tick <= 3; tick++) {
            CustomDrillEntity.tick(level, pos, state, drill);
            helper.assertTrue(
                    drill.debugValue(CustomDrillDebugMenu.PROGRESS) == tick
                            && Math.abs(AuraHelper.getVis(level, pos) - before) < 0.01F,
                    "Cycle vis cost was charged before completion at tick " + tick);
        }
        CustomDrillEntity.tick(level, pos, state, drill);
        float after = AuraHelper.getVis(level, pos);
        helper.assertTrue(
                OreDepositData.remainingOreAt(level, ore) == 29
                        && drill.debugOutput()
                                .getStackInSlot(0)
                                .is(net.minecraft.world.item.Items.RAW_IRON)
                        && before - after >= 0.49F,
                "Vis completion did not drain real aura vis atomically: "
                        + before
                        + " -> "
                        + after);
        helper.succeed();
    }
}
