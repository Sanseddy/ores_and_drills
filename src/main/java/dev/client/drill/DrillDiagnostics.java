package dev.client.drill;

import dev.world.block.entity.AbstractDrillBlockEntity.WorkStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector2i;

/** Passive read-only telemetry. Hints are render-only and never registered as input controls. */
public final class DrillDiagnostics {
    public static final int HINT_SIZE = 14;
    private static final Component MARK = Component.literal("i");
    private static final ClientTooltipPositioner POSITIONER =
            (w, h, mx, my, tw, th) ->
                    new Vector2i(TooltipBounds.x(w, mx, tw), TooltipBounds.fit(h, my - 12, th));
    private static final String KEY = "gui.ores_and_drills.drill_diagnostics.";

    private DrillDiagnostics() {}

    public static HoverHint hint(int x, int y, Supplier<List<Component>> rows) {
        return hint(x, y, label("title", "Drill diagnostics"), rows);
    }

    public static HoverHint hint(int x, int y, Component heading, Supplier<List<Component>> rows) {
        return new HoverHint(x, y, heading, rows);
    }

    public static HoverHint atInventoryLabel(
            int right, int labelY, Supplier<List<Component>> rows) {
        return hint(right - 18, labelY - 6, rows);
    }

    public static HoverHint atInventoryLabel(
            int right, int labelY, Component heading, Supplier<List<Component>> rows) {
        return hint(right - 18, labelY - 6, heading, rows);
    }

    /** A renderable, not a widget: it cannot receive clicks or keyboard focus. */
    public static final class HoverHint implements Renderable {
        private final Component heading;
        private final Supplier<List<Component>> rows;
        private int x;
        private int y;
        public boolean visible = true;
        private int lastWidth = -1;
        private int lastHeight = -1;
        private List<FormattedCharSequence> shown = List.of();
        private long nextRefresh;

        private HoverHint(int x, int y, Component heading, Supplier<List<Component>> rows) {
            setPosition(x, y);
            this.heading = heading;
            this.rows = rows;
        }

        public void setPosition(int x, int y) {
            this.x = x;
            this.y = y;
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            if (!visible
                    || x < 0
                    || y < 0
                    || x + HINT_SIZE > graphics.guiWidth()
                    || y + HINT_SIZE > graphics.guiHeight()) {
                nextRefresh = 0;
                return;
            }
            Minecraft minecraft = Minecraft.getInstance();
            boolean hovered =
                    mouseX >= x && mouseX < x + HINT_SIZE && mouseY >= y && mouseY < y + HINT_SIZE;
            graphics.drawCenteredString(
                    minecraft.font,
                    MARK,
                    x + HINT_SIZE / 2,
                    y + 3,
                    hovered ? 0xFFE6FAFF : 0xFF89AFBC);
            if (!hovered || minecraft.screen == null) {
                nextRefresh = 0;
                return;
            }
            int width = graphics.guiWidth(), height = graphics.guiHeight();
            long now = Util.getMillis();
            if (now >= nextRefresh || width != lastWidth || height != lastHeight) {
                nextRefresh = now + 200;
                lastWidth = width;
                lastHeight = height;
                shown = tooltipLines(minecraft.font, width, height, snapshot(heading, rows.get()));
            }
            enqueue(minecraft.screen, shown);
        }
    }

    /** Draw after the screen, without displacing another queued tooltip. */
    public static void enqueue(Screen screen, GuiGraphics graphics, Font font, Component message) {
        enqueue(screen, tooltipLines(font, graphics.guiWidth(), graphics.guiHeight(), message));
    }

    private static void enqueue(Screen screen, List<FormattedCharSequence> lines) {
        if (!lines.isEmpty()) screen.setTooltipForNextRenderPass(lines, POSITIONER, false);
    }

    private static List<FormattedCharSequence> tooltipLines(
            Font font, int width, int height, Component text) {
        int maxLines = TooltipBounds.maxLines(height);
        int maxWidth = TooltipBounds.maxWidth(width);
        if (maxLines < 1 || maxWidth < 16) return List.of();
        List<FormattedCharSequence> lines = font.split(text, maxWidth);
        if (lines.size() <= maxLines) return lines;
        if (maxLines == 1) return List.of(lines.getFirst());
        var shortened = new ArrayList<>(lines.subList(0, maxLines - 1));
        shortened.add(
                FormattedCharSequence.forward(
                        "\u2026", Style.EMPTY.withColor(ChatFormatting.GRAY)));
        return List.copyOf(shortened);
    }

    public static Component label(String id, String fallback, Object... args) {
        return Component.translatableWithFallback(KEY + id, fallback, args);
    }

    public static Component status(int id, boolean burner) {
        return switch (WorkStatus.fromId(id)) {
            case CHECKING -> label("status.checking", "● Checking");
            case NO_TARGET -> label("status.no_target", "● No ore in range");
            case REQUIREMENTS -> label("status.requirements", "● Requirements not met");
            case OUTPUT -> label("status.output", "● Output full");
            case POWER ->
                    burner
                            ? label("status.fuel", "● No fuel")
                            : label("status.energy", "● No energy");
            case MINING -> label("status.mining", "● Working");
        };
    }

    public static Component stack(ItemStack stack) {
        return stack.isEmpty()
                ? label("none", "empty")
                : label("stack", "%s Г—%s", stack.getHoverName(), stack.getCount());
    }

    /** Speed row: actual ores per second and the final colored percentage modifier. */
    public static Component speed(double actualSpeed, int bonusPercent) {
        return label(
                "effects",
                "Mining speed: %s/s (%s)",
                DrillSpeedFormat.speed(actualSpeed),
                DrillSpeedFormat.coloredPercent(bonusPercent));
    }

    /** Productivity row: final effective bonus only; the GUI bar is not repeated as text. */
    public static Component productivity(int productivityPercent) {
        return label(
                "productivity",
                "Productivity: %s",
                DrillSpeedFormat.coloredPercent(productivityPercent));
    }

    public static void drawTitle(GuiGraphics graphics, Font font, Component title, int width) {
        if (font.width(title) <= width) {
            graphics.drawString(font, title, 8, 6, 0x404040, false);
        } else {
            String ellipsis = "вЂ¦";
            String clipped =
                    font.plainSubstrByWidth(
                            title.getString(), Math.max(0, width - font.width(ellipsis)));
            graphics.drawString(font, clipped + ellipsis, 8, 6, 0x404040, false);
        }
    }

    private static MutableComponent snapshot(Component heading, List<Component> rows) {
        MutableComponent message = heading.copy().withStyle(ChatFormatting.AQUA);
        for (Component row : rows) {
            message.append(Component.literal("\n").append(row).withStyle(ChatFormatting.WHITE));
        }
        return message;
    }
}
