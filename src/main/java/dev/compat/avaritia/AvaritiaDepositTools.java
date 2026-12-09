package dev.compat.avaritia;

import dev.OresAndDrillsMod;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** Runs Re:Avaritia's normal drop conversion for a virtual deposit unit. */
public final class AvaritiaDepositTools {
    private static final ResourceLocation BLAZE_PICKAXE =
            ResourceLocation.fromNamespaceAndPath("avaritia", "blaze_pickaxe");

    private AvaritiaDepositTools() {}

    public static ItemStack smelt(
            ServerLevel level,
            BlockPos pos,
            BlockState ore,
            Player player,
            ItemStack tool,
            ItemStack drop) {
        if (!BLAZE_PICKAXE.equals(BuiltInRegistries.ITEM.getKey(tool.getItem()))
                || Smelter.APPLY == null
                || Smelter.FAILED.get()) {
            return drop;
        }
        // The helper changes the stack in-place and plays the native effect, but does not spawn it.
        // Leave spawning, reserve, experience and tool damage to the normal deposit path.
        List<ItemEntity> drops = new ArrayList<>(1);
        drops.add(
                new ItemEntity(
                        level,
                        pos.getX() + 0.5D,
                        pos.getY() + 0.5D,
                        pos.getZ() + 0.5D,
                        drop.copy()));
        try {
            if (Boolean.TRUE.equals(
                            Smelter.APPLY.invoke(null, player, level, pos, ore, tool, drops))
                    && drops.size() == 1
                    && !drops.getFirst().getItem().isEmpty()) {
                return drops.getFirst().getItem();
            }
        } catch (ReflectiveOperationException | LinkageError error) {
            if (Smelter.FAILED.compareAndSet(false, true)) {
                OresAndDrillsMod.LOGGER.warn(
                        "Re:Avaritia deposit smelting failed; preserving original loot", error);
            }
        }
        return drop;
    }

    private static final class Smelter {
        static final Method APPLY = find();
        static final AtomicBoolean FAILED = new AtomicBoolean();

        private static Method find() {
            try {
                return Class.forName("committee.nova.mods.avaritia.util.ToolUtils")
                        .getMethod(
                                "applyAutoSmeltDrops",
                                Player.class,
                                ServerLevel.class,
                                BlockPos.class,
                                BlockState.class,
                                ItemStack.class,
                                List.class);
            } catch (ReflectiveOperationException | LinkageError error) {
                OresAndDrillsMod.LOGGER.warn(
                        "Re:Avaritia's deposit smelting hook is unavailable", error);
                return null;
            }
        }
    }
}
