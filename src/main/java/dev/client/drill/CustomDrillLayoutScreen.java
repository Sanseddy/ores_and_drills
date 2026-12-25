package dev.client.drill;

import dev.drill.custom.CustomDrillGuiLayout;
import dev.drill.custom.CustomDrillGuiLayout.Widget;
import dev.drill.custom.CustomDrillLayoutMenu;
import java.util.ArrayList;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Positioning and assets are declarative; actual resources and slots come from the server menu. */
public final class CustomDrillLayoutScreen extends AbstractContainerScreen<CustomDrillLayoutMenu> {
    private final CustomDrillGuiLayout layout;

    public CustomDrillLayoutScreen(CustomDrillLayoutMenu menu, Inventory player, Component title) {
        super(menu, player, title);
        layout = menu.layout();
        imageWidth = layout.width();
        imageHeight = layout.height();
        inventoryLabelX = layout.inventoryX();
        inventoryLabelY = layout.inventoryY() - 12;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
        if (hoveredSlot != null && hoveredSlot.hasItem()) return;
        var hover = new ArrayList<Component>();
        for (Widget button : layout.widgets()) {
            int x = leftPos + button.x(), y = topPos + button.y();
            if (!button.tooltip().isEmpty()
                    && mx >= x
                    && mx < x + button.width()
                    && my >= y
                    && my < y + button.height()) {
                hover.add(format(button, button.tooltip()));
            }
        }
        if (!hover.isEmpty()) g.renderTooltip(font, hover, Optional.empty(), mx, my);
        if (hover.isEmpty()
                && menu.componentTooltips().size() > 0
                && hoveredSlot == null
                && mx >= leftPos + 8
                && mx < leftPos + Math.min(imageWidth - 8, 160)
                && my >= topPos + 4
                && my < topPos + 16) {
            var lines = new ArrayList<Component>();
            for (String line : menu.componentTooltips()) lines.add(Component.literal(line));
            g.renderTooltip(font, lines, Optional.empty(), mx, my);
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        if (layout.background() == null) {
            g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xff232323);
            g.fill(
                    leftPos + 1,
                    topPos + 1,
                    leftPos + imageWidth - 1,
                    topPos + imageHeight - 1,
                    0xffc6c6c6);
            g.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + 2, 0xffffffff);
            for (var slot : menu.slots)
                drawWell(g, leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18);
        } else {
            g.blit(
                    layout.background(),
                    leftPos,
                    topPos,
                    0,
                    0,
                    imageWidth,
                    imageHeight,
                    layout.textureWidth(),
                    layout.textureHeight());
        }
        for (Widget row : layout.widgets()) {
            if (row.kind() == CustomDrillGuiLayout.WidgetKind.LABEL) continue;
            int x = leftPos + row.x(), y = topPos + row.y();
            int amount = menu.metric(row.binding(), false), max = menu.metric(row.binding(), true);
            double fill = max <= 0 ? 0 : Math.clamp((double) amount / max, 0.0, 1.0);
            drawWell(g, x, y, row.width(), row.height());
            int w = row.width(), h = row.height(), dx = 0, dy = 0;
            switch (row.direction()) {
                case "up" -> {
                    h = (int) Math.round(h * fill);
                    dy = row.height() - h;
                }
                case "down" -> h = (int) Math.round(h * fill);
                case "left" -> {
                    w = (int) Math.round(w * fill);
                    dx = row.width() - w;
                }
                default -> w = (int) Math.round(w * fill);
            }
            if (w <= 0 || h <= 0) continue;
            if (row.texture() != null) {
                g.blit(
                        row.texture(),
                        x + dx,
                        y + dy,
                        row.u() + dx,
                        row.v() + dy,
                        w,
                        h,
                        row.textureWidth(),
                        row.textureHeight());
            } else {
                int tint = 0xff000000 | row.color();
                if (row.kind() == CustomDrillGuiLayout.WidgetKind.TANK) {
                    var fluid = menu.tank(row.binding());
                    if (!fluid.isEmpty()) {
                        var type =
                                net.neoforged.neoforge.client.extensions.common
                                        .IClientFluidTypeExtensions.of(fluid.getFluid());
                        int fluidColor = type.getTintColor(fluid);
                        if (fluidColor != -1) tint = fluidColor | 0xff000000;
                    }
                }
                g.fill(x + dx, y + dy, x + dx + w, y + dy + h, tint);
            }
        }
    }

    private static void drawWell(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xff373737);
        if (w > 2 && h > 2) {
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xff777777);
            g.fill(x + 1, y + h - 1, x + w, y + h, 0xffdddddd);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        Component heading = layout.title().isEmpty() ? title : Component.literal(layout.title());
        g.drawString(
                font,
                font.plainSubstrByWidth(heading.getString(), imageWidth - 16),
                8,
                6,
                0x404040,
                false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0x404040, false);
        for (Widget row : layout.widgets()) {
            if (row.text().isEmpty()) continue;
            g.drawString(
                    font,
                    font.plainSubstrByWidth(format(row, row.text()).getString(), row.width()),
                    row.x(),
                    row.y(),
                    row.color(),
                    false);
        }
    }

    private Component format(Widget row, String template) {
        int value = menu.metric(row.binding(), false), max = menu.metric(row.binding(), true);
        var fluid = menu.tank(row.binding());
        String text =
                template.replace("{value}", Integer.toString(value))
                        .replace("{max}", Integer.toString(max))
                        .replace(
                                "{percent}", (max <= 0 ? 0 : Math.round(100.0 * value / max)) + "%")
                        .replace(
                                "{fluid}", fluid.isEmpty() ? "–" : fluid.getHoverName().getString())
                        .replace("{status}", menu.status().getString());
        return text.startsWith("@")
                ? Component.translatable(text.substring(1))
                : Component.literal(text);
    }
}
