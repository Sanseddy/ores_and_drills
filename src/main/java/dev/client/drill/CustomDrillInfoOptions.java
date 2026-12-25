package dev.client.drill;

import dev.drill.custom.CustomDrillDebugMenu.InfoRow;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Local display choices only; neither the drill nor other players are affected. */
public final class CustomDrillInfoOptions {
    private static final InfoRow[] ROWS = InfoRow.values();
    private static final int ALL_ROWS = (1 << ROWS.length) - 1;
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue[] VALUES;
    private static int fallback = ALL_ROWS;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.push("diagnostic_rows");
        VALUES = new ModConfigSpec.BooleanValue[ROWS.length];
        for (InfoRow row : ROWS) {
            VALUES[row.ordinal()] =
                    builder.define(row.name().toLowerCase(java.util.Locale.ROOT), true);
        }
        builder.pop();
        SPEC = builder.build();
    }

    private CustomDrillInfoOptions() {}

    public static boolean visible(InfoRow row) {
        return SPEC.isLoaded() ? VALUES[row.ordinal()].get() : (fallback & bit(row)) != 0;
    }

    static void setVisible(InfoRow row, boolean visible) {
        if (SPEC.isLoaded()) {
            var value = VALUES[row.ordinal()];
            value.set(visible);
            value.save();
        } else {
            fallback = visible ? fallback | bit(row) : fallback & ~bit(row);
        }
    }

    private static int bit(InfoRow row) {
        return 1 << row.ordinal();
    }

    private static int currentMask() {
        int mask = 0;
        for (InfoRow row : ROWS) {
            if (visible(row)) mask |= bit(row);
        }
        return mask;
    }

    public static boolean hasVisibleRows() {
        return currentMask() != 0;
    }

    public static List<Component> lines(Function<InfoRow, Component> label) {
        return lines(currentMask(), label);
    }

    static List<Component> lines(int mask, Function<InfoRow, Component> label) {
        List<Component> result = new ArrayList<>();
        for (InfoRow row : ROWS) {
            if ((mask & bit(row)) != 0) result.add(label.apply(row));
        }
        return result;
    }
}
