package dev.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.world.block.entity.deposit.OreDepositDrops;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.ApplyBonusCount;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ApplyBonusCount.class)
public abstract class ApplyBonusCountMixin {
    @Shadow @Final private Holder<Enchantment> enchantment;

    @ModifyExpressionValue(
            method = "run",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;getCount()I"))
    private int oresAndDrills$fortuneStartsFromOne(
            int count,
            @Local(argsOnly = true) ItemStack output,
            @Local(argsOnly = true) LootContext context,
            @Local(ordinal = 0) int enchantmentLevel) {
        return enchantmentLevel > 0 && enchantment.is(Enchantments.FORTUNE)
                ? OreDepositDrops.fortuneInput(context, output, count)
                : count;
    }
}
