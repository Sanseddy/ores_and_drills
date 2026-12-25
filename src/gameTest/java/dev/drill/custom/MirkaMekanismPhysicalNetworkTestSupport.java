package dev.drill.custom;

import dev.world.level.levelgen.OreDepositData;
import mekanism.api.MekanismAPI;
import mekanism.api.RelativeSide;
import mekanism.api.chemical.ChemicalStack;
import mekanism.common.lib.transmitter.ConnectionType;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.TileEntityChemicalTank;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.transmitter.TileEntityPressurizedTube;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Mekanism physical tube fixture bodies, loaded only when the mod is installed. */
public final class MirkaMekanismPhysicalNetworkTestSupport {
    private MirkaMekanismPhysicalNetworkTestSupport() {}

    private static Block block(String id) {
        Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
        if (b == Blocks.AIR) throw new AssertionError("Missing block " + id);
        return b;
    }

    private static void place(GameTestHelper helper, BlockPos pos, String id) {
        helper.getLevel().setBlock(pos, block(id).defaultBlockState(), Block.UPDATE_ALL);
    }

    public static void mekanismTubesFeedAndDrainChemicals(GameTestHelper h) {
        var l = h.getLevel();
        var p =
                CustomDrillPowerGameTests.placeDrill(
                        h, "ores_and_drills:runtime_chemical_power_test");
        var ore = p.below(2);
        CustomDrillPowerGameTests.deposit(l, ore, 50);
        place(h, p.south(2), "mekanism:basic_chemical_tank");
        place(h, p.west(2), "mekanism:basic_chemical_tank");
        place(h, p.south(), "mekanism:basic_pressurized_tube");
        place(h, p.west(), "mekanism:basic_pressurized_tube");
        var input = (TileEntityChemicalTank) l.getBlockEntity(p.south(2));
        var output = (TileEntityChemicalTank) l.getBlockEntity(p.west(2));
        var hydrogen =
                MekanismAPI.CHEMICAL_REGISTRY.get(ResourceLocation.parse("mekanism:hydrogen"));
        var oxygen = MekanismAPI.CHEMICAL_REGISTRY.get(ResourceLocation.parse("mekanism:oxygen"));
        input.getChemicalTank().setStack(new ChemicalStack(hydrogen, 200));
        var trans = TransmissionType.CHEMICAL;
        var srcSide = RelativeSide.fromDirections(input.getDirection(), Direction.NORTH);
        var dstSide = RelativeSide.fromDirections(output.getDirection(), Direction.EAST);
        input.getConfig().getConfig(trans).setDataType(DataType.OUTPUT, srcSide);
        input.getConfig().sideChanged(trans, srcSide);
        output.getConfig().getConfig(trans).setDataType(DataType.INPUT, dstSide);
        output.getConfig().sideChanged(trans, dstSide);
        var tubeIn = ((TileEntityPressurizedTube) l.getBlockEntity(p.south())).getTransmitter();
        var tubeOut = ((TileEntityPressurizedTube) l.getBlockEntity(p.west())).getTransmitter();
        tubeIn.setConnectionTypeRaw(Direction.SOUTH, ConnectionType.PULL);
        tubeIn.refreshConnections();
        tubeOut.setConnectionTypeRaw(Direction.EAST, ConnectionType.PULL);
        tubeOut.refreshConnections();
        h.runAfterDelay(
                150,
                () -> {
                    var tank = output.getChemicalTank().getStack();
                    int mined = 50 - OreDepositData.remainingOreAt(l, ore);
                    h.assertTrue(
                            mined > 0 && tank.is(oxygen) && tank.getAmount() > 0,
                            "Mekanism tubes: mined="
                                    + mined
                                    + ", output="
                                    + tank
                                    + ", source="
                                    + input.getChemicalTank().getStack());
                    System.out.println(
                            "MIRKA MEK_TUBES mined=" + mined + " oxygen=" + tank.getAmount());
                    h.succeed();
                });
    }

    public static void mekanismSteamTubeFeedsDrill(GameTestHelper h) {
        var l = h.getLevel();
        var p = CustomDrillPowerGameTests.placeDrill(h, "ores_and_drills:runtime_mirka_mek_steam");
        var ore = p.below(2);
        CustomDrillPowerGameTests.deposit(l, ore, 50);
        place(h, p.south(2), "mekanism:basic_chemical_tank");
        place(h, p.south(), "mekanism:basic_pressurized_tube");
        var input = (TileEntityChemicalTank) l.getBlockEntity(p.south(2));
        var steam = MekanismAPI.CHEMICAL_REGISTRY.get(ResourceLocation.parse("mekanism:steam"));
        h.assertTrue(
                steam != null && steam != MekanismAPI.EMPTY_CHEMICAL,
                "Mekanism steam not registered");
        input.getChemicalTank().setStack(new ChemicalStack(steam, 200));
        var trans = TransmissionType.CHEMICAL;
        var side = RelativeSide.fromDirections(input.getDirection(), Direction.NORTH);
        input.getConfig().getConfig(trans).setDataType(DataType.OUTPUT, side);
        input.getConfig().sideChanged(trans, side);
        var tube = ((TileEntityPressurizedTube) l.getBlockEntity(p.south())).getTransmitter();
        tube.setConnectionTypeRaw(Direction.SOUTH, ConnectionType.PULL);
        tube.refreshConnections();
        h.runAfterDelay(
                150,
                () -> {
                    int mined = 50 - OreDepositData.remainingOreAt(l, ore);
                    h.assertTrue(
                            mined > 0, "Mekanism steam tube did not power drill: mined=" + mined);
                    System.out.println(
                            "MIRKA MEK_STEAM mined="
                                    + mined
                                    + " source="
                                    + input.getChemicalTank().getStack());
                    h.succeed();
                });
    }
}
