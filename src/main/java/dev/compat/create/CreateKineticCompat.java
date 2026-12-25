package dev.compat.create;

import dev.OresAndDrillsMod;
import dev.drill.custom.CustomDrillBlocks;
import dev.drill.custom.CustomDrillKinetics;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Loaded only after the mod list reports Create present. */
public final class CreateKineticCompat {
    private static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(Registries.BLOCK, OresAndDrillsMod.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, OresAndDrillsMod.MOD_ID);

    public static final DeferredHolder<Block, CustomDrillKineticPortBlock> PORT =
            BLOCKS.register(
                    "custom_drill_kinetic_port",
                    () ->
                            new CustomDrillKineticPortBlock(
                                    Block.Properties.of()
                                            .strength(3.5F)
                                            .noLootTable()
                                            .noOcclusion()
                                            .pushReaction(
                                                    net.minecraft.world.level.material.PushReaction
                                                            .BLOCK)));
    public static final DeferredHolder<
                    BlockEntityType<?>, BlockEntityType<CustomDrillKineticPortEntity>>
            PORT_BE =
                    BLOCK_ENTITIES.register(
                            "custom_drill_kinetic_port",
                            () ->
                                    BlockEntityType.Builder.of(
                                                    CustomDrillKineticPortEntity::new, PORT.get())
                                            .build(null));

    private CreateKineticCompat() {}

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
    }

    public static BlockState portState(
            Direction front, int x, int y, int z, Direction outward, boolean modeled) {
        return PORT.get()
                .defaultBlockState()
                .setValue(CustomDrillBlocks.FACING, front)
                .setValue(CustomDrillBlocks.X, x)
                .setValue(CustomDrillBlocks.Y, y)
                .setValue(CustomDrillBlocks.Z, z)
                .setValue(CustomDrillKineticPortBlock.OUTWARD, outward)
                .setValue(CustomDrillBlocks.MODELED, modeled);
    }

    public static boolean isPort(BlockState state) {
        return PORT.isBound() && state.is(PORT.get());
    }

    @Nullable
    public static CustomDrillKinetics.Reading read(ServerLevel level, BlockPos pos) {
        if (!isPort(level.getBlockState(pos))) return null;
        if (level.getBlockEntity(pos) instanceof CustomDrillKineticPortEntity kinetic) {
            return new CustomDrillKinetics.Reading(
                    true, Math.abs(kinetic.getSpeed()), kinetic.isOverStressed());
        }
        return new CustomDrillKinetics.Reading(false, 0.0D, false);
    }

    public static void updateStress(ServerLevel level, BlockPos pos, float stress) {
        if (level.getBlockEntity(pos) instanceof CustomDrillKineticPortEntity kinetic) {
            kinetic.updateDrillStress(stress);
        }
    }

    public static float readStress(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof CustomDrillKineticPortEntity kinetic) {
            return kinetic.currentDrillStress();
        }
        return 0.0F;
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        Block block = PORT.get();
        event.registerBlock(
                Capabilities.EnergyStorage.BLOCK,
                (level, pos, state, be, side) -> {
                    var entity = CustomDrillBlocks.getEntity(level, pos, state);
                    return entity == null ? null : entity.energyAt(state, side);
                },
                block);
        event.registerBlock(
                Capabilities.FluidHandler.BLOCK,
                (level, pos, state, be, side) -> {
                    var entity = CustomDrillBlocks.getEntity(level, pos, state);
                    return entity == null ? null : entity.fluidAt(state, side);
                },
                block);
        event.registerBlock(
                Capabilities.ItemHandler.BLOCK,
                (level, pos, state, be, side) -> {
                    var entity = CustomDrillBlocks.getEntity(level, pos, state);
                    return entity == null ? null : entity.itemsAt(state, side);
                },
                block);
    }
}
