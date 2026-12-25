package dev.world.item;

import dev.registry.ModBlocks;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

/** The three vanilla Factorio 1.1 module effects that mining drills in this mod can use. */
public final class DrillModuleItem extends Item {
    public static final int SLOT_COUNT = 3;

    // Wube's base prototypes, tag 1.1.110 (not 2.0 quality modules).
    public enum Grade {
        SPEED_1("speed_module_1", 20, 50, 0),
        SPEED_2("speed_module_2", 30, 60, 0),
        SPEED_3("speed_module_3", 50, 70, 0),
        PRODUCTIVITY_1("productivity_module_1", -5, 40, 4),
        PRODUCTIVITY_2("productivity_module_2", -10, 60, 6),
        PRODUCTIVITY_3("productivity_module_3", -15, 80, 10),
        EFFICIENCY_1("efficiency_module_1", 0, -30, 0),
        EFFICIENCY_2("efficiency_module_2", 0, -40, 0),
        EFFICIENCY_3("efficiency_module_3", 0, -50, 0);

        public final String id;
        public final int speed;
        public final int energy;
        public final int productivity;

        Grade(String id, int speed, int energy, int productivity) {
            this.id = id;
            this.speed = speed;
            this.energy = energy;
            this.productivity = productivity;
        }
    }

    public enum GradeEffect {
        SPEED,
        ENERGY,
        PRODUCTIVITY
    }

    private final Grade grade;

    public DrillModuleItem(Grade grade, Properties properties) {
        super(properties);
        this.grade = grade;
    }

    public Grade grade() {
        return grade;
    }

    public static boolean accepts(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof DrillModuleItem;
    }

    public static boolean supportsProductivity(Block drill) {
        return drill == ModBlocks.ADVANCED_MINING_DRILL.get()
                || drill == ModBlocks.ULTIMATE_MINING_DRILL.get();
    }

    public static boolean accepts(ItemStack stack, boolean supportsProductivity) {
        return accepts(stack)
                && (supportsProductivity
                        || ((DrillModuleItem) stack.getItem()).grade.productivity == 0);
    }

    /** Ignore all effects, including penalties, of a legacy module in an incompatible slot. */
    public static int effect(
            Container inventory, int start, GradeEffect effect, boolean supportsProductivity) {
        int result = 0;
        for (int slot = start; slot < start + SLOT_COUNT; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (accepts(stack, supportsProductivity)
                    && stack.getItem() instanceof DrillModuleItem module) {
                result +=
                        switch (effect) {
                            case SPEED -> module.grade.speed;
                            case ENERGY -> module.grade.energy;
                            case PRODUCTIVITY -> module.grade.productivity;
                        };
            }
        }
        return result;
    }

    @Override
    public void appendHoverText(
            ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        addEffect(tooltip, "speed", grade.speed);
        addEffect(tooltip, "energy", grade.energy);
        addEffect(tooltip, "productivity", grade.productivity);
        tooltip.add(
                Component.translatable(
                        grade.productivity == 0
                                ? "tooltip.ores_and_drills.drill_module.electric_only"
                                : "tooltip.ores_and_drills.drill_module.productivity_only"));
    }

    private static void addEffect(List<Component> tooltip, String key, int percent) {
        if (percent != 0) {
            tooltip.add(
                    Component.translatable(
                            "tooltip.ores_and_drills.drill_module." + key,
                            (percent > 0 ? "+" : "") + percent + "%"));
        }
    }
}
