package dev.drill.custom;

import dev.registry.ModBlocks;
import dev.world.block.AbstractDrillBlock;
import dev.world.block.entity.AbstractEnergyDrillBlockEntity;
import dev.world.level.levelgen.OreDepositData;
import java.lang.reflect.Field;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;

/** Modern Industrialization physical fixture bodies, loaded only when the mod is installed. */
public final class MirkaMIPhysicalNetworkTestSupport {
    private MirkaMIPhysicalNetworkTestSupport() {}

    private static Block block(String id) {
        Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
        if (b == Blocks.AIR) throw new AssertionError("Missing block " + id);
        return b;
    }

    private static void place(GameTestHelper h, BlockPos p, String id) {
        h.getLevel().setBlock(p, block(id).defaultBlockState(), Block.UPDATE_ALL);
    }

    private static Object mi(GameTestHelper h) throws Exception {
        for (Field f : GameTestHelper.class.getDeclaredFields()) {
            if (f.getType() == GameTestInfo.class) {
                f.setAccessible(true);
                return Class.forName(
                                "aztech.modern_industrialization.test.framework.MIGameTestHelper")
                        .getConstructor(GameTestInfo.class)
                        .newInstance(f.get(h));
            }
        }
        throw new AssertionError("No GameTestInfo");
    }

    private static void pipe(
            GameTestHelper h,
            BlockPos relative,
            String id,
            Direction source,
            Direction sink,
            boolean fluid)
            throws Exception {
        Object helper = mi(h);
        Class<?> type = Class.forName("aztech.modern_industrialization.pipes.api.PipeNetworkType");
        Object network =
                type.getMethod("get", ResourceLocation.class)
                        .invoke(null, ResourceLocation.parse(id));
        if (network == null)
            throw new AssertionError(
                    "Missing MI pipe type: " + id + " " + type.getMethod("getTypes").invoke(null));
        Consumer<Object> config =
                builder -> {
                    try {
                        builder.getClass()
                                .getMethod(
                                        fluid ? "addOutConnection" : "addInConnection",
                                        Direction.class)
                                .invoke(builder, source);
                        builder.getClass()
                                .getMethod("addInConnection", Direction.class)
                                .invoke(builder, sink);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                };
        helper.getClass()
                .getMethod("pipe", BlockPos.class, type, Consumer.class)
                .invoke(helper, relative, network, config);
    }

    private static void cableAbsolute(GameTestHelper h, BlockPos p) throws Exception {
        place(h, p, "modern_industrialization:pipe");
        Object pipe = h.getLevel().getBlockEntity(p);
        Class<?> type = Class.forName("aztech.modern_industrialization.pipes.api.PipeNetworkType");
        Object network =
                type.getMethod("get", ResourceLocation.class)
                        .invoke(
                                null,
                                ResourceLocation.parse("modern_industrialization:copper_cable"));
        Class<?> pipes = Class.forName("aztech.modern_industrialization.pipes.MIPipes");
        Object item =
                pipes.getMethod("getPipeItem", type)
                        .invoke(pipes.getField("INSTANCE").get(null), network);
        Object data = item.getClass().getField("defaultData").get(item);
        pipe.getClass()
                .getMethod(
                        "addPipe",
                        type,
                        Class.forName("aztech.modern_industrialization.pipes.api.PipeNetworkData"))
                .invoke(pipe, network, data);
        h.getLevel().blockUpdated(p, Blocks.AIR);
        h.assertTrue(
                h.getLevel().getBlockState(p).is(block("modern_industrialization:pipe")),
                "MI pipe not at desired absolute coordinate");
    }

    private static void nativeSource(GameTestHelper h, BlockPos p, Direction output)
            throws Exception {
        place(h, p, "modern_industrialization:lv_energy_output_hatch");
        Object be = h.getLevel().getBlockEntity(p);
        Object orientation = null;
        for (Class<?> c = be.getClass(); c != null && orientation == null; c = c.getSuperclass())
            for (Field f : c.getDeclaredFields())
                if (f.getName().equals("orientation")) {
                    f.setAccessible(true);
                    orientation = f.get(be);
                    break;
                }
        if (orientation == null) throw new AssertionError("Missing MI hatch orientation");
        orientation.getClass().getField("outputDirection").set(orientation, output);
        Object component = be.getClass().getMethod("getEnergyComponent").invoke(be);
        Class<?> sim = Class.forName("aztech.modern_industrialization.util.Simulation");
        long n =
                ((Number)
                                component
                                        .getClass()
                                        .getMethod("insertEu", long.class, sim)
                                        .invoke(
                                                component,
                                                10000000L,
                                                sim.getField("ACT").get(null)))
                        .longValue();
        h.assertTrue(n > 0, "MI hatch cannot be seeded");
        h.getLevel().invalidateCapabilities(p);
        System.out.println(
                "MIRKA MI_SOURCE EU="
                        + n
                        + " tier="
                        + be.getClass().getMethod("getCableTier").invoke(be));
    }

    public static void miSteamPipeFeedsDrillAndReturnsWater(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var p = CustomDrillPowerGameTests.placeDrill(h, "ores_and_drills:runtime_mirka_mi_steam");
        var ore = p.below(2);
        CustomDrillPowerGameTests.deposit(l, ore, 50);
        Fluid steam =
                BuiltInRegistries.FLUID.get(
                        ResourceLocation.parse("modern_industrialization:steam"));
        h.assertTrue(steam != Fluids.EMPTY, "MI steam missing");
        Object helper = mi(h);
        helper.getClass()
                .getMethod("creativeTank", BlockPos.class, Fluid.class)
                .invoke(helper, new BlockPos(4, 4, 6), steam);
        helper.getClass()
                .getMethod("emptyTank", BlockPos.class)
                .invoke(helper, new BlockPos(2, 4, 4));
        pipe(
                h,
                new BlockPos(4, 4, 5),
                "modern_industrialization:fluid_pipe",
                Direction.SOUTH,
                Direction.NORTH,
                true);
        pipe(
                h,
                new BlockPos(3, 4, 4),
                "modern_industrialization:fluid_pipe",
                Direction.EAST,
                Direction.WEST,
                true);
        h.runAfterDelay(
                100,
                () -> {
                    var output =
                            l.getCapability(
                                    Capabilities.FluidHandler.BLOCK, p.west(2), Direction.EAST);
                    h.assertTrue(output != null, "MI water tank capability missing");
                    var water = output.getFluidInTank(0);
                    int mined = 50 - OreDepositData.remainingOreAt(l, ore);
                    h.assertTrue(
                            mined > 0 && water.getFluid() == Fluids.WATER && water.getAmount() > 0,
                            "MI pipe transfer: mined=" + mined + ", water=" + water);
                    System.out.println(
                            "MIRKA MI_STEAM mined=" + mined + " water_mB=" + water.getAmount());
                    h.succeed();
                });
    }

    public static void miCableFeedsNativeEuDrill(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var p = CustomDrillPowerGameTests.placeDrill(h, "ores_and_drills:runtime_mi_power_test");
        var ore = p.below(2);
        CustomDrillPowerGameTests.deposit(l, ore, 50);
        nativeSource(h, p.south(2), Direction.NORTH);
        pipe(
                h,
                new BlockPos(4, 4, 5),
                "modern_industrialization:copper_cable",
                Direction.SOUTH,
                Direction.NORTH,
                false);
        h.runAfterDelay(
                120,
                () -> {
                    int mined = 50 - OreDepositData.remainingOreAt(l, ore);
                    h.assertTrue(
                            mined > 0, "MI cable did not power native EU drill; mined=" + mined);
                    System.out.println("MIRKA MI_NATIVE_EU mined=" + mined);
                    h.succeed();
                });
    }

    public static void miCableFeedsStockElectricDrill(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var p = h.absolutePos(new BlockPos(4, 4, 4));
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++)
                l.setBlock(p.offset(x, -1, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        l.setBlock(
                p,
                ModBlocks.ELECTRIC_MINING_DRILL
                        .get()
                        .defaultBlockState()
                        .setValue(AbstractDrillBlock.FACING, Direction.NORTH),
                Block.UPDATE_ALL);
        ModBlocks.ELECTRIC_STRUCTURE.placeParts(l, p, Direction.NORTH);
        var drill = (AbstractEnergyDrillBlockEntity) l.getBlockEntity(p);
        var ore = p.below(2);
        CustomDrillPowerGameTests.deposit(l, ore, 50);
        var port = ModBlocks.ELECTRIC_STRUCTURE.offset(p, Direction.NORTH, 1, 0, 2);
        h.assertTrue(
                l.getCapability(Capabilities.EnergyStorage.BLOCK, port, Direction.NORTH) != null,
                "stock rear FE port missing");
        Object miCap =
                Class.forName("aztech.modern_industrialization.api.energy.EnergyApi")
                        .getField("SIDED")
                        .get(null);
        Object gpCap =
                Class.forName("dev.technici4n.grandpower.api.ILongEnergyStorage")
                        .getField("BLOCK")
                        .get(null);
        @SuppressWarnings("unchecked")
        var mcap = (net.neoforged.neoforge.capabilities.BlockCapability<Object, Direction>) miCap;
        @SuppressWarnings("unchecked")
        var gcap = (net.neoforged.neoforge.capabilities.BlockCapability<Object, Direction>) gpCap;
        var stockNative = l.getCapability(mcap, port, Direction.NORTH);
        var stockGrand = l.getCapability(gcap, port, Direction.NORTH);
        System.out.println(
                "MIRKA MI_STOCK_CAP native="
                        + (stockNative == null ? "null" : stockNative.getClass().getName())
                        + " grand="
                        + (stockGrand == null ? "null" : stockGrand.getClass().getName()));
        var storageApi =
                Class.forName("aztech.modern_industrialization.api.energy.MIEnergyStorage");
        System.out.println(
                "MIRKA MI_STOCK_SIM eu="
                        + storageApi
                                .getMethod("receive", long.class, boolean.class)
                                .invoke(stockNative, 100L, true)
                        + " FE="
                        + drill.getEnergyStored());
        var cable = port.north();
        nativeSource(h, cable.north(), Direction.SOUTH);
        cableAbsolute(h, cable);
        h.runAfterDelay(
                150,
                () -> {
                    int mined = 50 - OreDepositData.remainingOreAt(l, ore);
                    System.out.println(
                            "MIRKA STOCK_FINAL core="
                                    + l.getBlockState(p)
                                    + " port="
                                    + l.getBlockState(port)
                                    + " cable="
                                    + l.getBlockState(cable)
                                    + " source="
                                    + l.getBlockState(cable.north())
                                    + " corePresent="
                                    + (l.getBlockEntity(p) == drill));
                    h.assertTrue(
                            mined > 0 && drill.getEnergyStored() > 0,
                            "MI cable to stock FE: mined="
                                    + mined
                                    + " FE="
                                    + drill.getEnergyStored());
                    System.out.println(
                            "MIRKA MI_STOCK mined=" + mined + " FE=" + drill.getEnergyStored());
                    h.succeed();
                });
    }

    public static void miStockFluidPipe(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var p = h.absolutePos(new BlockPos(4, 4, 4));
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++)
                l.setBlock(p.offset(x, -1, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        l.setBlock(
                p,
                ModBlocks.ADVANCED_MINING_DRILL
                        .get()
                        .defaultBlockState()
                        .setValue(AbstractDrillBlock.FACING, Direction.NORTH),
                Block.UPDATE_ALL);
        ModBlocks.ADVANCED_STRUCTURE.placeParts(l, p, Direction.NORTH);
        var port = ModBlocks.ADVANCED_STRUCTURE.offset(p, Direction.NORTH, 0, 0, 2);
        h.assertTrue(
                l.getCapability(Capabilities.FluidHandler.BLOCK, port, Direction.WEST) != null,
                "stock fluid port missing");
        var pipePos = port.west();
        var source = pipePos.west();
        var relPipe =
                new BlockPos(
                        4 + pipePos.getX() - p.getX(),
                        4 + pipePos.getY() - p.getY(),
                        4 + pipePos.getZ() - p.getZ());
        var relSource =
                new BlockPos(
                        4 + source.getX() - p.getX(),
                        4 + source.getY() - p.getY(),
                        4 + source.getZ() - p.getZ());
        // Both actual positions are checked; MI helper uses relative template coordinates.
        h.assertTrue(
                h.absolutePos(relPipe).equals(pipePos) && h.absolutePos(relSource).equals(source),
                "MI fixture coordinate mismatch");
        Fluid steam =
                BuiltInRegistries.FLUID.get(
                        ResourceLocation.parse("modern_industrialization:steam"));
        var helper = mi(h);
        helper.getClass()
                .getMethod("creativeTank", BlockPos.class, Fluid.class)
                .invoke(helper, relSource, steam);
        pipe(
                h,
                relPipe,
                "modern_industrialization:fluid_pipe",
                Direction.WEST,
                Direction.EAST,
                true);
        h.assertTrue(
                l.getBlockState(pipePos).is(block("modern_industrialization:pipe")),
                "MI pipe not next to stock fluid port");
        h.runAfterDelay(
                100,
                () -> {
                    var handler =
                            l.getCapability(Capabilities.FluidHandler.BLOCK, port, Direction.WEST);
                    h.assertTrue(handler != null, "stock fluid capability gone");
                    int mB = 0;
                    for (int i = 0; i < handler.getTanks(); i++) {
                        var stack = handler.getFluidInTank(i);
                        if (stack.getFluid() == steam) mB += stack.getAmount();
                    }
                    h.assertTrue(mB > 0, "MI steam not transferred to stock fluid tank");
                    System.out.println("MIRKA MI_STOCK_FLUID steam_mB=" + mB);
                    h.succeed();
                });
    }
}
