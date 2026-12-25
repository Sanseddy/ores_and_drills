package dev.world.geology.exploration;

import dev.OresAndDrillsMod;
import dev.network.ExplorationReportPayload;
import dev.registry.ModBlocks;
import dev.registry.ModDataComponents;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExplorationDiagnosticsGameTests {
    @GameTest(template = "empty")
    public static void waitStopRestartAndSave(GameTestHelper helper) {
        var world = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 4, 2));
        world.setBlock(pos, ModBlocks.EXPLORATION_DRILL.get().defaultBlockState(), 3);
        world.setBlock(pos.below(), Blocks.BEDROCK.defaultBlockState(), 3);
        var drill = (ExplorationDrillBlockEntity) world.getBlockEntity(pos);
        helper.assertTrue(
                drill.diagnostic() == ExplorationDrillDiagnostic.READY && !drill.hasBorehole(),
                "Fresh drill exposed a false borehole");
        helper.assertTrue(drill.start(), "Drill did not start");
        if (drill.energyPerTick() > 0) {
            tick(helper, drill);
            helper.assertTrue(
                    drill.diagnostic() == ExplorationDrillDiagnostic.WAIT_ENERGY
                            && drill.blockProgress() == 0,
                    "Empty buffer did not pause progress");
        }
        drill.stop();
        helper.assertTrue(
                drill.diagnostic() == ExplorationDrillDiagnostic.STOPPED
                        && drill.lastReport() != null,
                "Manual stop did not produce the report");
        var save = drill.saveWithoutMetadata(world.registryAccess());
        var copy = new ExplorationDrillBlockEntity(pos, drill.getBlockState());
        copy.loadWithComponents(save, world.registryAccess());
        helper.assertTrue(
                copy.diagnostic() == ExplorationDrillDiagnostic.STOPPED
                        && drill.lastReport().equals(copy.lastReport()),
                "End reason or report did not survive load");
        var previousReport = drill.lastReport();
        var legacy = save.copy();
        legacy.remove("FocusedReport");
        var oldInventory = new SimpleContainer(1);
        var oldSample = new ItemStack(ModBlocks.CORE_SAMPLE.get());
        oldSample.set(
                ModDataComponents.BOREHOLE_LOG.get(),
                new BoreholeLog(
                        pos,
                        pos.getY(),
                        java.util.List.of(),
                        java.util.Optional.empty(),
                        0,
                        0,
                        0,
                        false,
                        java.util.List.of(),
                        0,
                        java.util.List.of()));
        oldInventory.setItem(0, oldSample);
        var output = new CompoundTag();
        ContainerHelper.saveAllItems(output, oldInventory.getItems(), world.registryAccess());
        legacy.put("Output", output);
        copy.loadWithComponents(legacy, world.registryAccess());
        helper.assertTrue(
                copy.lastReport() != null
                        && copy.lastReport().legacy()
                        && copy.lastReport().site().equals(pos),
                "Old sample was not migrated to a report");
        helper.assertTrue(
                drill.start() && drill.lastReport() == previousReport,
                "Starting should not require an item or clear the previous report");
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
        try {
            var packet = new ExplorationReportPayload(4, pos, previousReport);
            ExplorationReportPayload.STREAM_CODEC.encode(buf, packet);
            helper.assertTrue(
                    packet.equals(ExplorationReportPayload.STREAM_CODEC.decode(buf)),
                    "Report payload changed ownership or data");
        } finally {
            buf.release();
        }
        drill.energyStorage().receiveEnergy(drill.energyCapacity(), false);
        for (int i = 0; i < drill.ticksPerBlock(); i++) tick(helper, drill);
        helper.assertTrue(
                drill.diagnostic() == ExplorationDrillDiagnostic.RUNNING
                        && drill.cursorY() == pos.getY() - 2
                        && world.getBlockState(pos.below()).is(Blocks.BEDROCK),
                "A laser-free seismic cycle should pass through bedrock without modifying it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void unloadedBoreholeAndDepthLimitDoNotSpendPower(GameTestHelper helper) {
        var world = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 4, 2));
        world.setBlock(pos, ModBlocks.EXPLORATION_DRILL.get().defaultBlockState(), 3);
        var drill = (ExplorationDrillBlockEntity) world.getBlockEntity(pos);
        helper.assertTrue(drill.start(), "Drill did not start");
        drill.energyStorage().receiveEnergy(drill.energyCapacity(), false);
        var save = drill.saveWithoutMetadata(world.registryAccess());
        var far = new BlockPos(25_000_000, drill.hole().getY(), 25_000_000);
        helper.assertTrue(!world.isLoaded(far), "Remote fixture chunk is loaded");
        save.putLong("Hole", far.asLong());
        drill.loadWithComponents(save, world.registryAccess());
        int before = drill.energyStored();
        tick(helper, drill);
        helper.assertTrue(
                drill.diagnostic() == ExplorationDrillDiagnostic.WAIT_CHUNK
                        && drill.energyStored() == before
                        && drill.blockProgress() == 0,
                "Unloaded chunk did not pause without energy use");
        save.putInt("Cursor", drill.bottomLimit());
        drill.loadWithComponents(save, world.registryAccess());
        tick(helper, drill);
        helper.assertTrue(
                drill.diagnostic() == ExplorationDrillDiagnostic.DEPTH_LIMIT
                        && drill.energyStored() == before,
                "Depth limit waited or consumed energy");
        helper.succeed();
    }

    private static void tick(GameTestHelper helper, ExplorationDrillBlockEntity drill) {
        ExplorationDrillBlockEntity.serverTick(
                helper.getLevel(), drill.getBlockPos(), drill.getBlockState(), drill);
    }
}
