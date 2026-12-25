package dev.drill.custom;

import dev.OresAndDrillsMod;
import dev.registry.ModBlocks;
import dev.world.level.levelgen.OreDepositData;
import dev.world.level.levelgen.OreDepositOrePalette;
import dev.world.level.levelgen.OreDepositStonePalette;
import java.lang.reflect.InvocationTargetException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CustomDrillPowerGameTests {
    private CustomDrillPowerGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void fluidPowerConsumesAndOutputsOnlyWhenPaid(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = placeDrill(helper, "ores_and_drills:runtime_power_sources_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        var state = drill.getBlockState();
        BlockPos ore = pos.below(2);
        deposit(level, ore, 30);
        var fuel = drill.fluidAt(state, Direction.SOUTH);
        var exhaust = drill.fluidAt(state, Direction.WEST);
        helper.assertTrue(fuel != null && exhaust != null, "Fluid power ports missing");
        helper.assertTrue(
                fuel.fill(new FluidStack(Fluids.LAVA, 54), IFluidHandler.FluidAction.EXECUTE) == 54,
                "Fuel port rejected lava");
        for (int tick = 0; tick < 9; tick++) CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                drill.fluidAmount("fuel") == 9
                        && drill.fluidAmount("exhaust") == 27
                        && OreDepositData.remainingOreAt(level, ore) == 30,
                "Tick fuel output/debit accounting is wrong: "
                        + drill.fluidAmount("fuel")
                        + " exhaust "
                        + drill.fluidAmount("exhaust"));
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                "fuel".equals(drill.workState())
                        && drill.fluidAmount("fuel") == 9
                        && drill.fluidAmount("exhaust") == 27
                        && OreDepositData.remainingOreAt(level, ore) == 30,
                "Insufficient fuel was spent or mining advanced without payment");
        fuel.fill(new FluidStack(Fluids.LAVA, 1), IFluidHandler.FluidAction.EXECUTE);
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                OreDepositData.remainingOreAt(level, ore) == 29
                        && drill.fluidAmount("fuel") == 5
                        && drill.fluidAmount("exhaust") == 30
                        && drill.debugOutput().getStackInSlot(0).is(Items.RAW_IRON),
                "Completing a fluid-powered cycle did not commit atomically");
        var saved = drill.saveWithoutMetadata(level.registryAccess());
        CustomDrillEntity restored = new CustomDrillEntity(pos, state);
        restored.loadWithComponents(saved, level.registryAccess());
        helper.assertTrue(
                restored.fluidAmount("fuel") == 5 && restored.fluidAmount("exhaust") == 30,
                "Fluid power buffers were not persisted");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void kineticNetworkDrivesAndStopsWithShaft(GameTestHelper helper) {
        if (!CustomDrillKinetics.available()) {
            OresAndDrillsMod.LOGGER.info("Kinetic GameTest skipped: Create is not installed");
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        BlockPos pos = placeDrill(helper, "ores_and_drills:runtime_kinetic_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        helper.assertTrue(drill != null, "Kinetic drill block entity missing");
        helper.assertTrue(
                CustomDrillKinetics.isPort(level.getBlockState(pos.above())),
                "Kinetic port cell was not installed at the configured top side");
        BlockPos motorPos = pos.above(2);
        BlockState motor = motorFacingDown();
        helper.assertTrue(motor != null, "Create creative motor missing");
        helper.assertTrue(
                level.setBlock(motorPos, motor, Block.UPDATE_ALL), "Could not place Create motor");
        BlockPos ore = pos.below(2);
        deposit(level, ore, 40);
        helper.runAfterDelay(
                70,
                () -> {
                    helper.assertTrue(
                            drill.kineticStressSU() == 8.0F, "Configured SU load was not applied");
                    var reading = CustomDrillKinetics.read(level, pos.above());
                    helper.assertTrue(
                            reading != null
                                    && reading.present()
                                    && reading.rpm() > 0.5D
                                    && !reading.overloaded(),
                            "Drill kinetic port did not join the real Create network: " + reading);
                    helper.assertTrue(
                            OreDepositData.remainingOreAt(level, ore) < 40,
                            "Kinetic drill did not mine from real shaft rotation");
                    helper.assertTrue(
                            level.setBlock(
                                    motorPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL),
                            "Could not remove motor");
                    helper.runAfterDelay(
                            8,
                            () -> {
                                helper.assertTrue(
                                        OreDepositData.remainingOreAt(level, ore) > 0,
                                        "Kinetic drill consumed the whole fixture unexpectedly");
                                int before = OreDepositData.remainingOreAt(level, ore);
                                for (int i = 0; i < 5; i++)
                                    CustomDrillEntity.tick(
                                            level, pos, drill.getBlockState(), drill);
                                helper.assertTrue(
                                        OreDepositData.remainingOreAt(level, ore) == before,
                                        "Drill kept mining after its kinetic network was broken");
                                helper.assertTrue(
                                        !drill.working(),
                                        "Drill reported working without rotation");
                                helper.succeed();
                            });
                });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void fluidOutputBackpressureStallsThenDrainsThroughCapability(
            GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = placeDrill(helper, "ores_and_drills:runtime_fluid_output_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        var state = drill.getBlockState();
        BlockPos ore = pos.below(2);
        deposit(level, ore, 30);
        var fuel = drill.fluidAt(state, Direction.SOUTH);
        var exhaust = drill.fluidAt(state, Direction.WEST);
        helper.assertTrue(fuel != null && exhaust != null, "Fluid power ports missing");
        helper.assertTrue(
                fuel.fill(new FluidStack(Fluids.LAVA, 20), IFluidHandler.FluidAction.EXECUTE) == 20,
                "Fuel port rejected lava");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                drill.fluidAmount("fuel") == 15
                        && drill.fluidAmount("exhaust") == 3
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 1,
                "First charged tick did not consume and fill the output tank");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                "power_output".equals(drill.workState())
                        && drill.fluidAmount("fuel") == 15
                        && drill.fluidAmount("exhaust") == 3
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 1
                        && OreDepositData.remainingOreAt(level, ore) == 30,
                "A full output tank did not stall before spending fuel or advancing progress");
        for (int expectedProgress = 2; expectedProgress <= 4; expectedProgress++) {
            helper.assertTrue(
                    exhaust.drain(1000, IFluidHandler.FluidAction.EXECUTE).getAmount() == 3,
                    "Output port capability did not expose stored water");
            CustomDrillEntity.tick(level, pos, state, drill);
            if (expectedProgress < 4) {
                helper.assertTrue(
                        drill.debugValue(CustomDrillDebugMenu.PROGRESS) == expectedProgress
                                && drill.fluidAmount("exhaust") == 3,
                        "Draining the output did not resume paid fluid ticks");
            }
        }
        helper.assertTrue(
                drill.fluidAmount("fuel") == 0
                        && drill.fluidAmount("exhaust") == 3
                        && OreDepositData.remainingOreAt(level, ore) == 29
                        && drill.debugOutput().getStackInSlot(0).is(Items.RAW_IRON),
                "Repeated output drains did not complete an atomic fluid-powered cycle");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 160)
    public static void fluidFractionalRemainderPersistsAcrossSave(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = placeDrill(helper, "ores_and_drills:runtime_fluid_fraction_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        var state = drill.getBlockState();
        BlockPos ore = pos.below(2);
        deposit(level, ore, 30);
        var fuel = drill.fluidAt(state, Direction.SOUTH);
        helper.assertTrue(fuel != null, "Fractional fuel port missing");
        helper.assertTrue(
                fuel.fill(new FluidStack(Fluids.LAVA, 3), IFluidHandler.FluidAction.EXECUTE) == 3,
                "Fuel port rejected lava");
        helper.assertTrue(
                drill.applyDirectComponent(
                        new ItemStack(Items.GOLD_INGOT), helper.makeMockPlayer(GameType.SURVIVAL)),
                "Fuel saver component was rejected");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                drill.fluidAmount("fuel") == 3
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 1,
                "Half-rate first tick should keep its fractional remainder instead of consuming"
                        + " fuel");
        var saved = drill.saveWithoutMetadata(level.registryAccess());
        var remainders = saved.getCompound("FluidPowerRemainders");
        helper.assertTrue(
                remainders.getInt("fuel") == 50,
                "Fractional fluid remainder was not persisted: " + remainders);
        CustomDrillEntity restored = new CustomDrillEntity(pos, state);
        restored.loadWithComponents(saved, level.registryAccess());
        restored.setLevel(level);
        CustomDrillEntity.tick(level, pos, state, restored);
        helper.assertTrue(
                restored.fluidAmount("fuel") == 2
                        && restored.debugValue(CustomDrillDebugMenu.PROGRESS) == 2,
                "Persisted remainder or saved progress was not applied on the next tick: fuel "
                        + restored.fluidAmount("fuel")
                        + " progress "
                        + restored.debugValue(CustomDrillDebugMenu.PROGRESS));
        CustomDrillEntity.tick(level, pos, state, restored);
        helper.assertTrue(
                restored.fluidAmount("fuel") == 2
                        && restored.debugValue(CustomDrillDebugMenu.PROGRESS) == 3,
                "Second half-rate remainder tick consumed when it should not");
        CustomDrillEntity.tick(level, pos, state, restored);
        helper.assertTrue(
                restored.fluidAmount("fuel") == 1
                        && OreDepositData.remainingOreAt(level, ore) == 29
                        && restored.debugOutput().getStackInSlot(0).is(Items.RAW_IRON)
                        && restored.debugValue(CustomDrillDebugMenu.PROGRESS) == 0,
                "Fractional payments did not add up to exactly one completed cycle after restore");
        CustomDrillEntity.tick(level, pos, state, restored);
        helper.assertTrue(
                restored.fluidAmount("fuel") == 1
                        && restored.debugValue(CustomDrillDebugMenu.PROGRESS) == 1
                        && OreDepositData.remainingOreAt(level, ore) == 29,
                "Restored drill did not start the next cycle after completion");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 160)
    public static void fluidAnyUsesFirstAvailableConfiguredSource(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = placeDrill(helper, "ores_and_drills:runtime_fluid_any_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        var state = drill.getBlockState();
        BlockPos ore = pos.below(2);
        deposit(level, ore, 30);
        var fuelA = drill.fluidAt(state, Direction.SOUTH);
        var fuelB = drill.fluidAt(state, Direction.WEST);
        helper.assertTrue(fuelA != null && fuelB != null, "Alternative fuel ports missing");
        helper.assertTrue(
                fuelB.fill(new FluidStack(Fluids.LAVA, 8), IFluidHandler.FluidAction.EXECUTE) == 8,
                "Second fuel port rejected lava");
        for (int tick = 0; tick < 4; tick++) CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                drill.fluidAmount("fuel_a") == 0
                        && drill.fluidAmount("fuel_b") == 0
                        && OreDepositData.remainingOreAt(level, ore) == 29,
                "ANY mode did not fall back to the available second fluid source");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 160)
    public static void fluidAnyPrefersEarlierSourceWithBothPresent(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = placeDrill(helper, "ores_and_drills:runtime_fluid_any_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        var state = drill.getBlockState();
        BlockPos ore = pos.below(2);
        deposit(level, ore, 30);
        var fuelA = drill.fluidAt(state, Direction.SOUTH);
        var fuelB = drill.fluidAt(state, Direction.WEST);
        helper.assertTrue(fuelA != null && fuelB != null, "Alternative fuel ports missing");
        helper.assertTrue(
                fuelA.fill(new FluidStack(Fluids.LAVA, 20), IFluidHandler.FluidAction.EXECUTE)
                        == 20,
                "First fuel port rejected lava");
        helper.assertTrue(
                fuelB.fill(new FluidStack(Fluids.LAVA, 20), IFluidHandler.FluidAction.EXECUTE)
                        == 20,
                "Second fuel port rejected lava");
        for (int tick = 0; tick < 4; tick++) CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                drill.fluidAmount("fuel_a") == 4
                        && drill.fluidAmount("fuel_b") == 20
                        && OreDepositData.remainingOreAt(level, ore) == 29,
                "ANY mode did not deterministically prefer the first configured source");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 160)
    public static void fluidAllRequiresAndSpendsEverySourceAtomically(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = placeDrill(helper, "ores_and_drills:runtime_fluid_all_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        var state = drill.getBlockState();
        BlockPos ore = pos.below(2);
        deposit(level, ore, 30);
        var fuelA = drill.fluidAt(state, Direction.SOUTH);
        var fuelB = drill.fluidAt(state, Direction.WEST);
        helper.assertTrue(fuelA != null && fuelB != null, "Combined fuel ports missing");
        helper.assertTrue(
                fuelA.fill(new FluidStack(Fluids.LAVA, 8), IFluidHandler.FluidAction.EXECUTE) == 8,
                "First fuel port rejected lava");
        CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                "fuel".equals(drill.workState())
                        && drill.fluidAmount("fuel_a") == 8
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 0,
                "Missing second required fluid source was not detected before spending");
        helper.assertTrue(
                fuelB.fill(new FluidStack(Fluids.LAVA, 8), IFluidHandler.FluidAction.EXECUTE) == 8,
                "Second fuel port rejected lava");
        for (int tick = 0; tick < 4; tick++) CustomDrillEntity.tick(level, pos, state, drill);
        helper.assertTrue(
                drill.fluidAmount("fuel_a") == 0
                        && drill.fluidAmount("fuel_b") == 0
                        && OreDepositData.remainingOreAt(level, ore) == 29,
                "ALL mode did not require and consume both fluid sources together");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 320)
    public static void chemicalPowerUsesRealMekanismCapability(GameTestHelper helper) {
        if (!ModList.get().isLoaded("mekanism")) {
            helper.succeed();
            return;
        }
        runOptionalSupport(
                "dev.drill.custom.MekanismPowerTestSupport", "runChemicalScenario", helper);
    }

    @GameTest(template = "empty", timeoutTicks = 320)
    public static void essentiaPowerUsesRealThaumaturgeCapability(GameTestHelper helper) {
        if (!ModList.get().isLoaded("thaumaturge")) {
            helper.succeed();
            return;
        }
        runOptionalSupport(
                "dev.drill.custom.ThaumaturgePowerTestSupport", "runEssentiaScenario", helper);
    }

    @GameTest(template = "empty", timeoutTicks = 240)
    public static void visPowerDrainsRealThaumaturgeAura(GameTestHelper helper) {
        if (!ModList.get().isLoaded("thaumaturge")) {
            helper.succeed();
            return;
        }
        runOptionalSupport(
                "dev.drill.custom.ThaumaturgePowerTestSupport", "runVisScenario", helper);
    }

    @GameTest(template = "empty", timeoutTicks = 320)
    public static void euPowerUsesRealModernIndustrializationCapability(GameTestHelper helper) {
        if (!ModList.get().isLoaded("modern_industrialization")) {
            helper.succeed();
            return;
        }
        runOptionalSupport(
                "dev.drill.custom.ModernIndustrializationPowerTestSupport",
                "runEuScenario",
                helper);
    }

    @GameTest(template = "empty", timeoutTicks = 240)
    public static void enderIoEnergyConduitFeedsStandardFePort(GameTestHelper helper) {
        if (!ModList.get().isLoaded("enderio")) {
            helper.succeed();
            return;
        }
        runOptionalSupport("dev.drill.custom.EnderIOPowerTestSupport", "runEnergyScenario", helper);
    }

    @GameTest(template = "empty", timeoutTicks = 240)
    public static void enderIoItemConduitExtractsStandardItemPort(GameTestHelper helper) {
        if (!ModList.get().isLoaded("enderio")) {
            helper.succeed();
            return;
        }
        runOptionalSupport("dev.drill.custom.EnderIOPowerTestSupport", "runItemScenario", helper);
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void enderIoFluidConduitsFeedAndExtractStandardFluidPorts(GameTestHelper helper) {
        if (!ModList.get().isLoaded("enderio")) {
            helper.succeed();
            return;
        }
        runOptionalSupport("dev.drill.custom.EnderIOPowerTestSupport", "runFluidScenario", helper);
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void typedSourcesStayDisabledWithoutOptionalMods(GameTestHelper helper) {
        helper.assertTrue(
                CustomDrillExternal.available(CustomDrillExternal.Kind.CHEMICAL)
                        == ModList.get().isLoaded("mekanism"),
                "Mekanism adapter availability did not follow the mod list");
        helper.assertTrue(
                CustomDrillExternal.available(CustomDrillExternal.Kind.ESSENTIA)
                        == ModList.get().isLoaded("thaumaturge"),
                "Thaumaturge adapter availability did not follow the mod list");
        helper.assertTrue(
                CustomDrillExternal.available(CustomDrillExternal.Kind.MI_EU)
                        == ModList.get().isLoaded("modern_industrialization"),
                "Modern Industrialization adapter availability did not follow the mod list");
        helper.assertTrue(
                CustomDrillExternal.visAvailable() == ModList.get().isLoaded("thaumaturge"),
                "Vis adapter availability did not follow the mod list");
        helper.succeed();
    }

    private static void runOptionalSupport(String className, String method, GameTestHelper helper) {
        try {
            Class.forName(className).getMethod(method, GameTestHelper.class).invoke(null, helper);
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new RuntimeException(cause);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(
                    "Optional test support failed to load: " + className, exception);
        }
    }

    static BlockPos placeDrill(GameTestHelper helper, String profileId) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 4, 4));
        for (int x = -1; x <= 2; x++)
            for (int z = -1; z <= 2; z++)
                level.setBlock(
                        pos.offset(x, -1, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        for (int y = 0; y <= 3; y++)
            for (int x = -1; x <= 2; x++)
                for (int z = -1; z <= 2; z++)
                    if (x != 0 || z != 0 || y > 0)
                        level.setBlock(
                                pos.offset(x, y, z),
                                Blocks.AIR.defaultBlockState(),
                                Block.UPDATE_ALL);
        ResourceLocation id = ResourceLocation.parse(profileId);
        var profile = CustomDrillProfiles.get(id);
        if (profile == null) throw new IllegalStateException("Missing fixture " + profileId);
        var state =
                ModBlocks.CUSTOM_DRILL
                        .get()
                        .defaultBlockState()
                        .setValue(CustomDrillBlocks.FACING, Direction.NORTH);
        level.setBlock(pos, state, Block.UPDATE_ALL);
        ModBlocks.CUSTOM_DRILL
                .get()
                .setPlacedBy(
                        level,
                        pos,
                        level.getBlockState(pos),
                        null,
                        CustomDrillBlocks.kit(id, profile.name()));
        return pos;
    }

    private static BlockState motorFacingDown() {
        Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:creative_motor"));
        if (block == Blocks.AIR) return null;
        BlockState state = block.defaultBlockState();
        for (Property<?> property : state.getProperties()) {
            if (property instanceof DirectionProperty direction
                    && property.getName().equals("facing"))
                return state.setValue(direction, Direction.DOWN);
        }
        return state;
    }

    static void deposit(ServerLevel level, BlockPos pos, int amount) {
        level.setBlock(pos, ModBlocks.ORE_DEPOSIT.get().defaultBlockState(), Block.UPDATE_ALL);
        OreDepositData.set(
                level,
                pos,
                OreDepositStonePalette.indexOf(level, Blocks.STONE),
                OreDepositOrePalette.indexOf(level, Blocks.IRON_ORE),
                amount,
                0,
                0,
                2);
    }
}
