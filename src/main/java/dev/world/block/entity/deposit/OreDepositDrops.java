package dev.world.block.entity.deposit;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

public final class OreDepositDrops {
    private static final ThreadLocal<SingleBase> SINGLE_BASE = new ThreadLocal<>();

    private OreDepositDrops() {}

    public static ItemStack singleBaseDrop(
            ServerLevel level,
            BlockPos pos,
            BlockState oreState,
            @Nullable Entity entity,
            ItemStack tool) {
        SingleBase previous = SINGLE_BASE.get();
        SingleBase scope =
                new SingleBase(
                        level,
                        Vec3.atCenterOf(pos),
                        oreState,
                        tool,
                        Collections.newSetFromMap(new IdentityHashMap<>()));
        SINGLE_BASE.set(scope);
        try {
            ItemStack drop = firstDrop(level, pos, oreState, entity, tool);
            return scope.fortuneResults().isEmpty() && drop.getCount() > 1
                    ? drop.copyWithCount(1)
                    : drop;
        } finally {
            if (previous == null) {
                SINGLE_BASE.remove();
            } else {
                SINGLE_BASE.set(previous);
            }
        }
    }

    /** Substitute one base item for Minecraft's own Fortune formula, only on this loot roll. */
    public static int fortuneInput(LootContext context, ItemStack stack, int count) {
        SingleBase scope = SINGLE_BASE.get();
        if (scope != null && scope.matches(context) && count > 0) {
            return scope.fortuneResults().add(stack) ? 1 : count;
        }
        return count;
    }

    /** Normalize loot entries without Fortune before the table splits or copies their stacks. */
    public static Consumer<ItemStack> normalizeBase(LootContext context, Consumer<ItemStack> sink) {
        SingleBase scope = SINGLE_BASE.get();
        if (scope == null || !scope.matches(context)) {
            return sink;
        }
        return stack -> {
            if (stack.getCount() > 1 && !scope.fortuneResults().contains(stack)) {
                sink.accept(stack.copyWithCount(1));
            } else {
                sink.accept(stack);
            }
        };
    }

    private record SingleBase(
            ServerLevel level,
            Vec3 origin,
            BlockState ore,
            ItemStack tool,
            Set<ItemStack> fortuneResults) {
        boolean matches(LootContext context) {
            return context.getLevel() == level
                    && context.getParamOrNull(LootContextParams.BLOCK_STATE) == ore
                    && context.getParamOrNull(LootContextParams.TOOL) == tool
                    && origin.equals(context.getParamOrNull(LootContextParams.ORIGIN));
        }
    }

    public static ItemStack firstDrop(ServerLevel level, BlockPos pos, BlockState oreState) {
        for (ItemStack drop : Block.getDrops(oreState, level, pos, null)) {
            if (!drop.isEmpty()) {
                return drop.copy();
            }
        }

        return ItemStack.EMPTY;
    }

    public static ItemStack firstDrop(
            ServerLevel level,
            BlockPos pos,
            BlockState oreState,
            @Nullable Entity entity,
            ItemStack tool) {
        for (ItemStack drop : Block.getDrops(oreState, level, pos, null, entity, tool)) {
            if (!drop.isEmpty()) {
                return drop.copy();
            }
        }

        return ItemStack.EMPTY;
    }
}
