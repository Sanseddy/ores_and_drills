package dev.client.drill;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;

class DrillSpeedFormatTest {
    @Test
    void formatsActualSpeedWithLanguageDecimalSeparator() {
        assertEquals("0,90", DrillSpeedFormat.formatSpeed(0.75D * 1.20D, ","));
        assertEquals("0,75", DrillSpeedFormat.formatSpeed(0.75D, ","));
        assertEquals("2.00", DrillSpeedFormat.formatSpeed(2.0D, "."));
    }

    @Test
    void formatsFinalPercentageBonusWithSignAndSemanticColor() {
        assertEquals("+20%", DrillSpeedFormat.percentBonus(20));
        assertEquals("0%", DrillSpeedFormat.percentBonus(0));
        assertEquals("-5%", DrillSpeedFormat.percentBonus(-5));

        assertEquals(
                TextColor.fromLegacyFormat(ChatFormatting.GREEN),
                DrillSpeedFormat.coloredPercent(20).getStyle().getColor());
        assertEquals(
                TextColor.fromLegacyFormat(ChatFormatting.RED),
                DrillSpeedFormat.coloredPercent(-5).getStyle().getColor());
        assertEquals(
                TextColor.fromLegacyFormat(ChatFormatting.GRAY),
                DrillSpeedFormat.coloredPercent(0).getStyle().getColor());
    }
}
