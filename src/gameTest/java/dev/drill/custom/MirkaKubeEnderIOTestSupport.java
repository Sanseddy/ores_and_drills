package dev.drill.custom;

import dev.world.level.levelgen.OreDepositData;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/** Loaded reflectively only when Ender IO is present. */
public final class MirkaKubeEnderIOTestSupport {
    private static final String BLOCKS = "com.enderio.enderio.init.EIOBlocks";
    private static final String ENERGY_CONFIG =
            "com.enderio.enderio.content.conduits.type.energy.EnergyConduitConnectionConfig";
    private static final String FLUID_CONFIG =
            "com.enderio.enderio.content.conduits.type.fluid.FluidConduitConnectionConfig";
    private static final String ITEM_CONFIG =
            "com.enderio.enderio.content.conduits.type.item.ItemConduitConnectionConfig";
    private static final String REDSTONE_CONTROL = "com.enderio.enderio.api.io.RedstoneControl";
    private static final String CONNECTION_CONFIG =
            "com.enderio.enderio.api.conduits.connection.config.ConnectionConfig";

    private MirkaKubeEnderIOTestSupport() {}

    public static void runEnergyScenario(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_enderio_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        helper.assertTrue(drill != null, "Ender IO energy drill missing");
        var state = drill.getBlockState();
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);
        BlockPos bundlePos = pos.south();
        BlockPos sourcePos = pos.south(2);
        helper.assertTrue(
                level.setBlock(
                        bundlePos, block("CONDUIT_BUNDLE").defaultBlockState(), Block.UPDATE_ALL),
                "Could not place Ender IO conduit bundle");
        helper.assertTrue(
                level.setBlock(
                        sourcePos, block("CREATIVE_POWER").defaultBlockState(), Block.UPDATE_ALL),
                "Could not place Ender IO creative power");
        Object holder = conduit(level, "enderio:ore_flux_conduit");
        Object bundle = attachConduit(level, bundlePos, holder, helper);
        configure(bundle, holder, Direction.NORTH, energyConfig());
        configure(bundle, holder, Direction.SOUTH, energyConfig());
        helper.runAfterDelay(
                50,
                () -> {
                    helper.assertTrue(
                            OreDepositData.remainingOreAt(level, ore) < 30,
                            "Ender IO energy conduit did not feed the drill from creative power");
                    helper.assertTrue(
                            drill.energyInput().getEnergyStored() > 0,
                            "Drill never received FE through the Ender IO conduit network");
                    helper.succeed();
                });
    }

    public static void runItemScenario(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_enderio_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        helper.assertTrue(drill != null, "Ender IO item drill missing");
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);
        BlockPos bundlePos = pos.north();
        BlockPos chestPos = pos.north(2);
        helper.assertTrue(
                level.setBlock(
                        bundlePos, block("CONDUIT_BUNDLE").defaultBlockState(), Block.UPDATE_ALL),
                "Could not place Ender IO item conduit bundle");
        level.setBlock(chestPos, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
        Object holder = conduit(level, "enderio:ore_item_conduit");
        Object bundle = attachConduit(level, bundlePos, holder, helper);
        configure(bundle, holder, Direction.SOUTH, itemConfig(false, true));
        configure(bundle, holder, Direction.NORTH, itemConfig(true, false));
        helper.assertTrue(
                drill.energyInput().receiveEnergy(5000, false) == 5000,
                "Could not preload drill FE for the item conduit test");
        helper.runAfterDelay(
                60,
                () -> {
                    Container chest = (Container) level.getBlockEntity(chestPos);
                    helper.assertTrue(
                            chest != null && chest.countItem(Items.RAW_IRON) > 0,
                            "Ender IO item conduit did not extract mined ore into the chest");
                    helper.assertTrue(
                            OreDepositData.remainingOreAt(level, ore) < 30,
                            "Preloaded FE did not power mining for the item conduit test");
                    helper.succeed();
                });
    }

    public static void runFluidScenario(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_enderio_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        helper.assertTrue(drill != null, "Ender IO fluid drill missing");
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);
        BlockPos inputBundlePos = pos.west();
        BlockPos inputTankPos = pos.west(2);
        BlockPos outputBundlePos = pos.east();
        BlockPos outputTankPos = pos.east(2);
        helper.assertTrue(
                level.setBlock(
                        inputBundlePos,
                        block("CONDUIT_BUNDLE").defaultBlockState(),
                        Block.UPDATE_ALL),
                "Could not place input fluid conduit bundle");
        helper.assertTrue(
                level.setBlock(
                        outputBundlePos,
                        block("CONDUIT_BUNDLE").defaultBlockState(),
                        Block.UPDATE_ALL),
                "Could not place output fluid conduit bundle");
        helper.assertTrue(
                level.setBlock(
                        inputTankPos, block("FLUID_TANK").defaultBlockState(), Block.UPDATE_ALL),
                "Could not place input Ender IO fluid tank");
        helper.assertTrue(
                level.setBlock(
                        outputTankPos, block("FLUID_TANK").defaultBlockState(), Block.UPDATE_ALL),
                "Could not place output Ender IO fluid tank");
        IFluidHandler inputTank =
                level.getCapability(Capabilities.FluidHandler.BLOCK, inputTankPos, Direction.EAST);
        helper.assertTrue(inputTank != null, "Ender IO input fluid tank has no fluid capability");
        int filled =
                inputTank.fill(new FluidStack(Fluids.LAVA, 200), IFluidHandler.FluidAction.EXECUTE);
        helper.assertTrue(filled > 0, "Ender IO input fluid tank rejected lava");

        Object fluid = conduit(level, "enderio:ore_fluid_conduit");
        Object inputBundle = attachConduit(level, inputBundlePos, fluid, helper);
        configure(inputBundle, fluid, Direction.EAST, fluidConfig(true, false));
        configure(inputBundle, fluid, Direction.WEST, fluidConfig(false, true));
        Object outputBundle = attachConduit(level, outputBundlePos, fluid, helper);
        configure(outputBundle, fluid, Direction.WEST, fluidConfig(false, true));
        configure(outputBundle, fluid, Direction.EAST, fluidConfig(true, false));

        helper.runAfterDelay(
                70,
                () -> {
                    IFluidHandler outputTank =
                            level.getCapability(
                                    Capabilities.FluidHandler.BLOCK, outputTankPos, Direction.WEST);
                    helper.assertTrue(
                            outputTank != null,
                            "Ender IO output fluid tank has no fluid capability");
                    FluidStack stored = outputTank.getFluidInTank(0);
                    helper.assertTrue(
                            stored.getFluid() == Fluids.WATER && stored.getAmount() > 0,
                            "Ender IO fluid conduit did not transfer drill exhaust water: "
                                    + stored);
                    helper.assertTrue(
                            OreDepositData.remainingOreAt(level, ore) < 30,
                            "Fluid delivered through Ender IO conduits did not power the drill");
                    helper.succeed();
                });
    }

    private static Block block(String field) throws Exception {
        Object deferred = Class.forName(BLOCKS).getField(field).get(null);
        return (Block) deferred.getClass().getMethod("get").invoke(deferred);
    }

    private static Object conduit(ServerLevel level, String id) throws Exception {
        Object key =
                Class.forName("com.enderio.enderio.api.EnderIORegistries$Keys")
                        .getField("CONDUIT")
                        .get(null);
        @SuppressWarnings("unchecked")
        Registry<Object> registry =
                (Registry<Object>) level.registryAccess().registryOrThrow((ResourceKey) key);
        ResourceKey<Object> conduitKey =
                ResourceKey.create((ResourceKey) key, ResourceLocation.parse(id));
        return registry.getHolder(conduitKey)
                .orElseThrow(() -> new AssertionError("Missing Ender IO conduit " + id));
    }

    private static Object attachConduit(
            ServerLevel level, BlockPos pos, Object holder, GameTestHelper helper)
            throws Exception {
        BlockEntity entity = level.getBlockEntity(pos);
        helper.assertTrue(entity != null, "Ender IO conduit bundle block entity missing");
        Method add =
                entity.getClass()
                        .getMethod(
                                "addConduit",
                                Holder.class,
                                Direction.class,
                                net.minecraft.world.entity.player.Player.class);
        Object result =
                add.invoke(
                        entity,
                        holder,
                        Direction.NORTH,
                        helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL));
        helper.assertFalse(
                result.getClass().getSimpleName().equals("Blocked"),
                "Ender IO rejected conduit insertion: " + result);
        return entity;
    }

    private static void configure(Object bundle, Object holder, Direction side, Object config)
            throws Exception {
        Method set =
                bundle.getClass()
                        .getMethod(
                                "setConnectionConfig",
                                Holder.class,
                                Direction.class,
                                Class.forName(CONNECTION_CONFIG));
        set.invoke(bundle, holder, side, config);
    }

    private static Object config(
            String className, boolean insert, boolean extract, boolean redstone) throws Exception {
        Class<?> type = Class.forName(className);
        Object config = type.getField("DEFAULT").get(null);
        config = type.getMethod("withIsInsert", boolean.class).invoke(config, insert);
        config = type.getMethod("withIsExtract", boolean.class).invoke(config, extract);
        if (redstone && extract) {
            Object alwaysActive =
                    Class.forName(REDSTONE_CONTROL).getField("ALWAYS_ACTIVE").get(null);
            config =
                    type.getMethod("withExtractRedstoneControl", Class.forName(REDSTONE_CONTROL))
                            .invoke(config, alwaysActive);
        }
        return config;
    }

    private static Object energyConfig() throws Exception {
        return config(ENERGY_CONFIG, true, true, false);
    }

    private static Object itemConfig(boolean insert, boolean extract) throws Exception {
        return config(ITEM_CONFIG, insert, extract, true);
    }

    private static Object fluidConfig(boolean insert, boolean extract) throws Exception {
        return config(FLUID_CONFIG, insert, extract, true);
    }
}
