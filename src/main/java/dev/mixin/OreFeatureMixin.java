package dev.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.world.level.levelgen.DepositWorldgenGuard;
import dev.world.level.levelgen.VanillaOreVein;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleTest;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** OreFeature writes sections directly, bypassing WorldGenRegion.setBlock protection. */
@Mixin(OreFeature.class)
public abstract class OreFeatureMixin {
    @WrapOperation(
            method = "doPlace",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/level/levelgen/feature/OreFeature;canPlaceOre(Lnet/minecraft/world/level/block/state/BlockState;Ljava/util/function/Function;Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/levelgen/feature/configurations/OreConfiguration;Lnet/minecraft/world/level/levelgen/feature/configurations/OreConfiguration$TargetBlockState;Lnet/minecraft/core/BlockPos$MutableBlockPos;)Z"))
    private boolean oresAndDrills$skipGravelInPlannedPatch(
            BlockState host,
            Function<BlockPos, BlockState> adjacent,
            RandomSource random,
            OreConfiguration config,
            OreConfiguration.TargetBlockState target,
            BlockPos.MutableBlockPos pos,
            Operation<Boolean> original,
            @Local(argsOnly = true) WorldGenLevel level) {
        // Preserve vanilla RNG consumption even for blocked positions.
        boolean allowed = original.call(host, adjacent, random, config, target, pos);
        return allowed
                && (!target.state.is(Blocks.GRAVEL)
                        || !DepositWorldgenGuard.blocksGravel(level, pos));
    }

    @WrapOperation(
            method = "canPlaceOre",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/level/levelgen/structure/templatesystem/RuleTest;test(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/util/RandomSource;)Z"))
    private static boolean oresAndDrills$checkDepositHost(
            RuleTest rule,
            BlockState host,
            RandomSource random,
            Operation<Boolean> original,
            @Local(argsOnly = true) OreConfiguration config,
            @Local(argsOnly = true) OreConfiguration.TargetBlockState target,
            @Local(argsOnly = true) BlockPos.MutableBlockPos pos) {
        return VanillaOreVein.checkedHost(
                config, target, pos, host, original.call(rule, host, random));
    }

    /** TINY/SMALL deposit veins take the selected positions instead of writing ore. */
    @WrapOperation(
            method = "doPlace",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/level/chunk/LevelChunkSection;setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState oresAndDrills$captureDepositVein(
            LevelChunkSection section,
            int x,
            int y,
            int z,
            BlockState state,
            boolean useLocks,
            Operation<BlockState> original,
            @Local BlockPos.MutableBlockPos pos) {
        if (VanillaOreVein.capture(pos, state)) {
            return section.getBlockState(x, y, z);
        }
        return original.call(section, x, y, z, state, useLocks);
    }
}
