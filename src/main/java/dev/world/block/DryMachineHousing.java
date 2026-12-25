package dev.world.block;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;

/**
 * Prevents world fluids replacing a machine cell even when its collision bounds are empty or too
 * small for vanilla's legacy solid flag. A machine's NeoForge fluid tank is unrelated to this
 * vanilla waterlogging contract.
 */
public interface DryMachineHousing extends LiquidBlockContainer {
    @Override
    default boolean canPlaceLiquid(
            @Nullable Player player,
            BlockGetter level,
            BlockPos pos,
            BlockState state,
            Fluid fluid) {
        return false;
    }

    @Override
    default boolean placeLiquid(
            LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid) {
        return false;
    }
}
