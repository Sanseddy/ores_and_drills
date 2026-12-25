package dev.drill.custom;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaPull;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaConduit;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaStorage;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaTransport;
import dev.world.level.levelgen.OreDepositData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** Thaumaturge conduit assertions, loaded only when the mod is installed. */
public final class ThaumaturgeEssentiaConduitTestSupport {
    private static final ResourceLocation PROFILE =
            ResourceLocation.parse("ores_and_drills:runtime_essentia_power_test");

    private ThaumaturgeEssentiaConduitTestSupport() {}

    private static Holder<IAspect> aspect(ServerLevel level, String id) {
        return level.registryAccess()
                .registryOrThrow(IAspect.REGISTRY_KEY)
                .getHolderOrThrow(
                        ResourceKey.create(IAspect.REGISTRY_KEY, ResourceLocation.parse(id)));
    }

    public static void conduitCapabilitiesRespectSidesSimulationFiltersAndFill(
            GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_essentia_power_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        helper.assertTrue(drill != null, "Essentia conduit fixture drill missing");

        Holder<IAspect> ignis = aspect(level, "thaumaturge:ignis");
        Holder<IAspect> aqua = aspect(level, "thaumaturge:aqua");
        IEssentiaStorage inputStorage =
                level.getCapability(EssentiaCapabilities.STORAGE, pos, Direction.SOUTH);
        IEssentiaStorage outputStorage =
                level.getCapability(EssentiaCapabilities.STORAGE, pos, Direction.WEST);
        IEssentiaConduit input =
                level.getCapability(EssentiaCapabilities.CONDUIT, pos, Direction.SOUTH);
        IEssentiaConduit output =
                level.getCapability(EssentiaCapabilities.CONDUIT, pos, Direction.WEST);
        IEssentiaTransport inputTransport =
                level.getCapability(EssentiaCapabilities.TRANSPORT, pos, Direction.SOUTH);
        IEssentiaTransport outputTransport =
                level.getCapability(EssentiaCapabilities.TRANSPORT, pos, Direction.WEST);
        helper.assertTrue(
                inputStorage != null
                        && outputStorage != null
                        && input != null
                        && output != null
                        && inputTransport != null
                        && outputTransport != null,
                "Essentia STORAGE/CONDUIT/TRANSPORT capabilities were not exposed on their ports");
        helper.assertTrue(
                level.getCapability(EssentiaCapabilities.CONDUIT, pos, Direction.NORTH) == null
                        && level.getCapability(EssentiaCapabilities.CONDUIT, pos, Direction.EAST)
                                == null
                        && level.getCapability(EssentiaCapabilities.TRANSPORT, pos, Direction.NORTH)
                                == null,
                "Essentia conduit capability leaked onto an unconfigured face");

        helper.assertTrue(
                input.connectsOn(Direction.SOUTH)
                        && input.receivesOn(Direction.SOUTH)
                        && !input.releasesOn(Direction.SOUTH)
                        && !input.connectsOn(Direction.NORTH)
                        && !input.receivesOn(Direction.WEST)
                        && !input.connectsOn(null),
                "Input conduit side semantics are wrong");
        helper.assertTrue(
                output.connectsOn(Direction.WEST)
                        && output.releasesOn(Direction.WEST)
                        && !output.receivesOn(Direction.WEST)
                        && !output.connectsOn(Direction.SOUTH),
                "Output conduit side semantics are wrong");

        EssentiaPull inputPull = input.pull(Direction.SOUTH);
        helper.assertTrue(
                inputPull.isActive()
                        && inputPull.strength() == 128
                        && ignis.equals(inputPull.aspect())
                        && input.pull(Direction.NORTH).strength() == 0
                        && input.pullThreshold() == 0
                        && output.pull(Direction.WEST).strength() == 0,
                "Conduit suction/filter semantics are wrong: " + inputPull);
        helper.assertTrue(
                inputTransport.canInputFrom(Direction.SOUTH)
                        && !inputTransport.canOutputTo(Direction.SOUTH)
                        && outputTransport.canOutputTo(Direction.WEST)
                        && !outputTransport.canInputFrom(Direction.WEST),
                "Legacy TRANSPORT view does not mirror CONDUIT side semantics");

        helper.assertTrue(
                input.insert(ignis, 1, Direction.SOUTH, true) == 1
                        && input.roomFor(ignis, Direction.SOUTH) == 64
                        && inputStorage.amount(ignis) == 0
                        && input.heldAmount(Direction.SOUTH) == 0,
                "Input conduit simulation mutated the tank or reported wrong room");
        helper.assertTrue(
                input.insert(ignis, 1, Direction.SOUTH, false) == 1
                        && inputStorage.amount(ignis) == 1
                        && ignis.equals(input.heldAspect(Direction.SOUTH))
                        && input.heldAmount(Direction.SOUTH) == 1
                        && input.heldAspect(Direction.NORTH) == null
                        && input.heldAmount(Direction.NORTH) == 0,
                "Input conduit insert or held view is wrong");
        helper.assertTrue(
                input.insert(aqua, 1, Direction.SOUTH, false) == 0
                        && input.insert(aqua, 1, Direction.SOUTH, true) == 0
                        && input.roomFor(aqua, Direction.SOUTH) == 0
                        && inputStorage.amount(ignis) == 1
                        && inputStorage.amount(aqua) == 0,
                "Input conduit accepted an aspect outside its filter");
        helper.assertTrue(
                input.insert(ignis, 1, Direction.NORTH, false) == 0
                        && input.insert(ignis, 1, Direction.WEST, true) == 0
                        && input.roomFor(ignis, Direction.NORTH) == 0
                        && inputStorage.amount(ignis) == 1,
                "Input conduit accepted insertion from the wrong side");
        helper.assertTrue(
                output.insert(ignis, 1, Direction.WEST, false) == 0
                        && output.insert(ignis, 1, Direction.WEST, true) == 0
                        && output.roomFor(ignis, Direction.WEST) == 0
                        && output.heldAmount(Direction.WEST) == 0
                        && outputStorage.amount(ignis) == 0,
                "Output conduit accepted insertion or exposed unexpected contents");
        helper.assertTrue(
                inputStorage.insert(ignis, 64, false) == 63
                        && inputStorage.amount(ignis) == 64
                        && input.pull(Direction.SOUTH).strength() == 0
                        && input.roomFor(ignis, Direction.SOUTH) == 0
                        && input.insert(ignis, 1, Direction.SOUTH, false) == 0
                        && inputStorage.amount(ignis) == 64,
                "Full input tank did not stop accepting essentia or capacity overflowed");
        helper.succeed();
    }

    public static void conduitOutputStallsWhenFullAndResumesAfterDrain(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_essentia_power_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        helper.assertTrue(drill != null, "Essentia conduit fixture drill missing");
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);
        Holder<IAspect> ignis = aspect(level, "thaumaturge:ignis");
        Holder<IAspect> aqua = aspect(level, "thaumaturge:aqua");
        BlockState state = drill.getBlockState();

        IEssentiaStorage inputStorage =
                level.getCapability(EssentiaCapabilities.STORAGE, pos, Direction.SOUTH);
        IEssentiaStorage outputStorage =
                level.getCapability(EssentiaCapabilities.STORAGE, pos, Direction.WEST);
        IEssentiaConduit input =
                level.getCapability(EssentiaCapabilities.CONDUIT, pos, Direction.SOUTH);
        IEssentiaConduit output =
                level.getCapability(EssentiaCapabilities.CONDUIT, pos, Direction.WEST);
        helper.assertTrue(
                inputStorage != null && outputStorage != null && input != null && output != null,
                "Essentia conduit/scenario capabilities missing");
        helper.assertTrue(
                input.insert(ignis, 20, Direction.SOUTH, false) == 20
                        && inputStorage.amount(ignis) == 20,
                "Input conduit did not accept bulk simulated source essentia");

        for (int tick = 0; tick < 8; tick++) CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                inputStorage.amount(ignis) == 18
                        && outputStorage.amount(ignis) == 1
                        && ignis.equals(output.heldAspect(Direction.WEST))
                        && output.heldAmount(Direction.WEST) == 1
                        && OreDepositData.remainingOreAt(level, ore) == 29,
                "First essentia cycle did not charge two and produce one output atomically");
        helper.assertTrue(
                output.extract(aqua, 1, Direction.WEST, false) == 0
                        && output.extract(ignis, 1, Direction.SOUTH, false) == 0
                        && output.extract(ignis, 1, Direction.WEST, true) == 1
                        && outputStorage.amount(ignis) == 1,
                "Output conduit simulation, aspect or side validation is wrong");
        helper.assertTrue(
                output.extract(ignis, 1, Direction.WEST, false) == 1
                        && outputStorage.amount(ignis) == 0
                        && output.heldAmount(Direction.WEST) == 0,
                "Output conduit did not drain the stored essentia");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 1
                        && inputStorage.amount(ignis) == 18
                        && outputStorage.amount(ignis) == 0,
                "Drill did not resume after output conduit drain");

        for (int tick = 0; tick < 7; tick++) CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                inputStorage.amount(ignis) == 16
                        && outputStorage.amount(ignis) == 1
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 0
                        && OreDepositData.remainingOreAt(level, ore) == 28,
                "Second cycle did not complete with the produced essentia stored");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                "power_output".equals(drill.workState())
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 0
                        && inputStorage.amount(ignis) == 16
                        && outputStorage.amount(ignis) == 1
                        && OreDepositData.remainingOreAt(level, ore) == 28,
                "Full essentia output tank did not stall before progress or payment");
        helper.assertTrue(
                output.extract(ignis, 1, Direction.WEST, false) == 1
                        && outputStorage.amount(ignis) == 0,
                "Could not drain full output conduit for resume");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 1
                        && inputStorage.amount(ignis) == 16
                        && outputStorage.amount(ignis) == 0
                        && !"power_output".equals(drill.workState()),
                "Drill did not resume after draining the full output tank");
        helper.succeed();
    }

    public static void essentiaTanksAndConduitPersistAcrossNbtAndReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_essentia_power_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        helper.assertTrue(drill != null, "Essentia persistence fixture drill missing");
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);
        Holder<IAspect> ignis = aspect(level, "thaumaturge:ignis");
        BlockState state = drill.getBlockState();

        IEssentiaStorage inputStorage =
                level.getCapability(EssentiaCapabilities.STORAGE, pos, Direction.SOUTH);
        IEssentiaStorage outputStorage =
                level.getCapability(EssentiaCapabilities.STORAGE, pos, Direction.WEST);
        IEssentiaConduit input =
                level.getCapability(EssentiaCapabilities.CONDUIT, pos, Direction.SOUTH);
        helper.assertTrue(
                inputStorage != null && outputStorage != null && input != null,
                "Essentia persistence capabilities missing");
        helper.assertTrue(
                input.insert(ignis, 10, Direction.SOUTH, false) == 10
                        && inputStorage.amount(ignis) == 10,
                "Could not fill essentia input through conduit");
        for (int tick = 0; tick < 8; tick++) CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                inputStorage.amount(ignis) == 8
                        && outputStorage.amount(ignis) == 1
                        && OreDepositData.remainingOreAt(level, ore) == 29,
                "Essentia fixture did not reach the persistence state");

        CompoundTag saved = drill.saveWithoutMetadata(level.registryAccess());
        CustomDrillEntity restored = new CustomDrillEntity(pos, state);
        restored.loadWithComponents(saved, level.registryAccess());
        restored.setLevel(level);
        Object restoredIn =
                restored.externalCapabilityAt(
                        state, Direction.SOUTH, CustomDrillExternal.Kind.ESSENTIA);
        Object restoredOut =
                restored.externalCapabilityAt(
                        state, Direction.WEST, CustomDrillExternal.Kind.ESSENTIA);
        helper.assertTrue(
                restoredIn instanceof IEssentiaStorage in
                        && in.amount(ignis) == 8
                        && restoredOut instanceof IEssentiaStorage out
                        && out.amount(ignis) == 1,
                "Essentia input/output tanks did not persist through NBT");
        CustomDrillEntity.tick(level, pos, state, restored);
        helper.assertTrue(
                "power_output".equals(restored.workState())
                        && restored.debugValue(CustomDrillDebugMenu.PROGRESS) == 0,
                "Restored full essentia output did not stall the next cycle");

        CustomDrillProfiles.Profile before = CustomDrillProfiles.get(PROFILE);
        CustomDrillProfiles.reload(level.getServer().getResourceManager());
        CustomDrillProfiles.Profile after = CustomDrillProfiles.get(PROFILE);
        helper.assertTrue(
                before != null && after != null && before != after,
                "Essentia profile reload did not replace the profile");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                "power_output".equals(drill.workState())
                        && inputStorage.amount(ignis) == 8
                        && outputStorage.amount(ignis) == 1,
                "Reload lost essentia tanks or froze the full-output stall");
        IEssentiaConduit reloadedOutput =
                level.getCapability(EssentiaCapabilities.CONDUIT, pos, Direction.WEST);
        helper.assertTrue(
                reloadedOutput != null
                        && reloadedOutput.extract(ignis, 1, Direction.WEST, false) == 1
                        && outputStorage.amount(ignis) == 0,
                "Reload did not keep the output conduit usable");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 1
                        && inputStorage.amount(ignis) == 8
                        && outputStorage.amount(ignis) == 0,
                "Reloaded drill did not resume from the preserved essentia tank");
        helper.succeed();
    }
}
