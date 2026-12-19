package dev.client.config;

import dev.client.drill.DrillDiagnostics;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Layout and lazy read-only telemetry shared by the config and world creation screens. */
public final class ConfigDiagnostics {
    private static final int EDGE = 8;
    private static final int CONTROL_Y = 8;
    private static final int GAP = 5;
    private static final Component TITLE =
            DrillDiagnostics.label("config_title", "Configuration diagnostics");
    private ConfigDiagnostics() {}

    public static DrillDiagnostics.HoverHint hint(int width, Supplier<List<Component>> rows) {
        return DrillDiagnostics.hint(
                Math.max(0, width - EDGE - DrillDiagnostics.HINT_SIZE), CONTROL_Y, TITLE, rows);
    }

    public static Component label(String key, String fallback, Object... args) {
        return DrillDiagnostics.label("config." + key, fallback, args);
    }

    public static int footerWidth(int width, int count) {
        return Math.max(1, Math.min(100, (width - EDGE * 2 - (count - 1) * GAP) / count));
    }

    public static int footerX(int width, int count, int index) {
        int buttonWidth = footerWidth(width, count);
        return (width - count * buttonWidth - (count - 1) * GAP) / 2
                + index * (buttonWidth + GAP);
    }

    public static String clip(Font font, Component label, int pixels) {
        String text = label.getString();
        if (font.width(text) <= pixels) return text;
        String suffix = "…";
        return pixels < font.width(suffix) ? ""
                : font.plainSubstrByWidth(text, pixels - font.width(suffix)) + suffix;
    }

    public static void title(GuiGraphics graphics, Font font, Component text, int width, int y) {
        int safeMargin = EDGE + DrillDiagnostics.HINT_SIZE + GAP;
        centered(graphics, font, text, width, safeMargin, y, 0xFFFFFF);
    }

    public static void centered(
            GuiGraphics graphics, Font font, Component text, int width, int margin, int y, int color) {
        graphics.drawCenteredString(font, clip(font, text, width - margin * 2), width / 2, y, color);
    }
}
