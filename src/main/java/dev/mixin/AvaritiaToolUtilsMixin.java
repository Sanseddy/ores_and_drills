package dev.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.registry.ModBlocks;
import dev.world.level.levelgen.OreDepositData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.CommonHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Lets the Infinity Pickaxe's hammer sweep take one unit instead of deleting a deposit. */
@Pseudo
@Mixin(targets = "committee.nova.mods.avaritia.util.ToolUtils", remap = false)
public abstract class AvaritiaToolUtilsMixin {
    @WrapOperation(
            method =
                    "destroyMaterialBlocks(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/BlockPos;I)V",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/level/block/Block;canHarvestBlock(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;)Z",
                            remap = false),
            require = 0,
            remap = false)
    private static boolean oresAndDrills$mineDepositInsteadOfRemoving(
            Block block,
            BlockState state,
            BlockGetter world,
            BlockPos pos,
            Player player,
            Operation<Boolean> original,
            @Local(argsOnly = true) BlockPos origin) {
        if (!state.is(ModBlocks.ORE_DEPOSIT.get())
                && !(pos.equals(origin) && state.is(ModBlocks.EXHAUSTED_ORE_DEPOSIT.get()))) {
            return original.call(block, state, world, pos, player);
        }
        // Vanilla already mined the center before invoking Item#mineBlock (and it may now be
        // exhausted). Do not consume a second unit or break the new shell in the same swing.
        if (!pos.equals(origin)
                && world instanceof ServerLevel level
                && player instanceof ServerPlayer serverPlayer
                && !serverPlayer.isCreative()
                && level.mayInteract(serverPlayer, pos)) {
            var gameMode = serverPlayer.gameMode.getGameModeForPlayer();
            if (!serverPlayer.blockActionRestricted(level, pos, gameMode)
                    && !CommonHooks.fireBlockBreak(level, gameMode, serverPlayer, pos, state)
                            .isCanceled()
                    && level.getBlockState(pos).is(ModBlocks.ORE_DEPOSIT.get())) {
                // Calling the held item's mineBlock here would recursively start another sweep.
                OreDepositData.mineByPlayerBeforeRemoval(level, pos, state, serverPlayer);
            }
        }
        // Skip the foreign drop collection and direct removal for this virtual block.
        return false;
    }
}
