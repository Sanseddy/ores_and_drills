package dev.client.drill;

import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Formats drill mining speeds and signed modifiers for the compact Factorio-style tooltip. */
public final class DrillSpeedFormat {
    private static final String DECIMAL_SEPARATOR_KEY =
            "tooltip.ores_and_drills.mining_drill.decimal_separator";

    private DrillSpeedFormat() {}

    public static String speed(double value) {
        return formatSpeed(value, Language.getInstance().getOrDefault(DECIMAL_SEPARATOR_KEY, "."));
    }

    /** Fixed two decimals so 0.90 and 0.75 line up; uses the language's decimal separator. */
    public static String formatSpeed(double value, String decimalSeparator) {
        String formatted = String.format(Locale.ROOT, "%.2f", value);
        return ".".equals(decimalSeparator) ? formatted : formatted.replace(".", decimalSeparator);
    }

    public static String percentBonus(int percent) {
        return (percent > 0 ? "+" : "") + percent + "%";
    }

    /** Positive modifiers are green, negative modifiers red, and neutral modifiers gray. */
    public static Component coloredPercent(int percent) {
        MutableComponent value = Component.literal(percentBonus(percent));
        ChatFormatting color =
                percent > 0
                        ? ChatFormatting.GREEN
                        : percent < 0 ? ChatFormatting.RED : ChatFormatting.GRAY;
        return value.withStyle(color);
    }
}
