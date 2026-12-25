package dev.client.drill;

import dev.drill.custom.CustomDrillDebugMenu.InfoRow;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Inline controls so changing labels never closes or reopens the drill inventory on the server. */
public final class CustomDrillInfoPanel {
    private final List<AbstractWidget> controls = new ArrayList<>();
    private final int x;
    private final int y;
    private final int w;
    private static final int HEIGHT = 149;
    private boolean close;
    private int focused = -1;

    public CustomDrillInfoPanel(Font font, int width, int height) {
        w = Math.min(256, width - 12);
        x = (width - w) / 2;
        y = Math.max(3, (height - HEIGHT) / 2);
        InfoRow[] rows = InfoRow.values();
        int columnWidth = (w - 20) / 2;
        for (int i = 0; i < rows.length; i++) {
            InfoRow row = rows[i];
            controls.add(
                    Checkbox.builder(label(row.name().toLowerCase(Locale.ROOT)), font)
                            .pos(x + 10 + (i % 2) * columnWidth, y + 23 + (i / 2) * 19)
                            .maxWidth(columnWidth - 4)
                            .selected(CustomDrillInfoOptions.visible(row))
                            .onValueChange(
                                    (button, checked) ->
                                            CustomDrillInfoOptions.setVisible(row, checked))
                            .build());
        }
        controls.add(
                Button.builder(CommonComponents.GUI_DONE, button -> close = true)
                        .bounds(x + (w - 80) / 2, y + HEIGHT - 25, 80, 20)
                        .build());
    }

    public static Component label(String key) {
        return Component.translatable("gui.ores_and_drills.custom_drill_info." + key);
    }

    public void render(GuiGraphics graphics, Font font, int mx, int my, float partialTick) {
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), 0x90000000);
        graphics.fill(x, y, x + w, y + HEIGHT, 0xff8a8a8a);
        graphics.fill(x + 1, y + 1, x + w - 1, y + HEIGHT - 1, 0xff252525);
        graphics.drawCenteredString(font, label("title"), x + w / 2, y + 8, 0xffeeeeee);
        for (var control : controls) {
            control.render(graphics, mx, my, partialTick);
        }
    }

    /** Returns true only if the panel should close. */
    public boolean click(double x, double y, int button) {
        for (int i = 0; i < controls.size(); i++) {
            if (controls.get(i).mouseClicked(x, y, button)) {
                focus(i);
                break;
            }
        }
        return close;
    }

    public boolean keyPressed(int key, int scancode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) return true;
        if (key == GLFW.GLFW_KEY_TAB) {
            boolean backwards = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
            focus(
                    focused < 0 && backwards
                            ? controls.size() - 1
                            : Math.floorMod(focused + (backwards ? -1 : 1), controls.size()));
        } else if (focused >= 0) {
            controls.get(focused).keyPressed(key, scancode, modifiers);
        }
        return close;
    }

    private void focus(int index) {
        if (focused >= 0) controls.get(focused).setFocused(false);
        focused = index;
        controls.get(focused).setFocused(true);
    }
}
