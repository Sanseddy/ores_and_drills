package dev.client.geology;

import dev.client.geology.layout.Rect;
import dev.client.geology.layout.TextFit;
import dev.client.geology.layout.TextMeasure;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/** Anchored popup drawn independently of the station's sidebar layout. */
final class OreFilterPopup {
    private static final int ROW = 16;
    private static final int PAD = 4;
    private static final int MAX_ROWS = 8;
    private static final int SEARCH = 22;
    private EditBox search;
    private List<String> entries = List.of();
    private List<String> options = List.of();
    private boolean open;
    private int offset;
    private int cursor = -1;

    boolean isOpen() {
        return open;
    }

    void open(Font font, Component hint, List<String> all, Rect bounds) {
        open = true;
        offset = 0;
        cursor = -1;
        entries = all;
        options = all;
        search =
                new EditBox(
                        font,
                        bounds.x() + PAD,
                        bounds.y() + PAD,
                        Math.max(1, bounds.width() - 2 * PAD),
                        16,
                        hint);
        search.setMaxLength(80);
        search.setHint(hint);
        search.setFocused(true);
        search.setResponder(value -> applySearch(value, true));
    }

    /** Keep the typed query when new scan results update the detected ore catalog. */
    void updateOptions(List<String> all) {
        entries = all;
        if (open) {
            applySearch(search.getValue(), false);
        }
    }

    private void applySearch(String value, boolean queryChanged) {
        String[] words = normalize(value).split("(?U)\\s+");
        String current = cursor >= 0 && cursor < options.size() ? options.get(cursor) : null;
        options =
                entries.stream()
                        .filter(
                                ore -> {
                                    String searchable =
                                            normalize(
                                                    ore
                                                            + " "
                                                            + SurveyText.blockName(ore)
                                                                    .getString());
                                    for (String word : words) {
                                        if (!searchable.contains(word)) return false;
                                    }
                                    return true;
                                })
                        .toList();
        if (queryChanged) {
            offset = 0;
            cursor = -1;
        } else {
            cursor = current == null ? -1 : options.indexOf(current);
        }
    }

    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC)
                .strip()
                .toLowerCase(Locale.ROOT)
                .replace('\u0451', '\u0435');
    }

    private void placeSearch(Rect bounds) {
        search.setX(bounds.x() + PAD);
        search.setY(bounds.y() + PAD);
        search.setWidth(Math.max(1, bounds.width() - 2 * PAD));
    }

    void charTyped(char character, int modifiers) {
        search.charTyped(character, modifiers);
    }

    void close() {
        open = false;
    }

    Rect bounds(int x, int top, int right, int bottom, int height, int count) {
        int wanted = Math.min(MAX_ROWS, Math.max(1, count)) * ROW + 2 * PAD + SEARCH;
        int below = height - bottom - 5;
        int above = top - 5;
        boolean down = below >= wanted || below >= above;
        int rows =
                Math.min(
                        Math.min(MAX_ROWS, Math.max(1, count)),
                        Math.max(0, ((down ? below : above) - 2 * PAD - SEARCH) / ROW));
        if (rows == 0) {
            return Rect.EMPTY;
        }
        int popupHeight = rows * ROW + 2 * PAD + SEARCH;
        return new Rect(x, down ? bottom + 1 : top - popupHeight - 1, right - x, popupHeight);
    }

    private static int rows(Rect bounds) {
        return Math.max(0, (bounds.height() - 2 * PAD - SEARCH) / ROW);
    }

    private int start(Rect bounds, int count) {
        return Mth.clamp(offset, 0, Math.max(0, count - rows(bounds)));
    }

    void scroll(Rect bounds, double amount) {
        if (amount == 0) return;
        int count = options.size();
        int steps = Math.max(1, (int) Math.round(Math.abs(amount)));
        offset =
                Mth.clamp(
                        start(bounds, count) + (amount > 0 ? -steps : steps),
                        0,
                        Math.max(0, count - rows(bounds)));
        cursor = -1;
    }

    void click(Rect bounds, double mouseX, double mouseY, int button, Consumer<String> toggle) {
        placeSearch(bounds);
        if (mouseY < bounds.y() + PAD + SEARCH) {
            search.mouseClicked(mouseX, mouseY, button);
            return;
        }
        int right = bounds.right() - (options.size() > rows(bounds) ? 9 : PAD);
        if (mouseX < bounds.x() + PAD || mouseX >= right) return;
        int row = (int) Math.floor((mouseY - bounds.y() - PAD - SEARCH) / ROW);
        if (row >= 0
                && row < rows(bounds)
                && start(bounds, options.size()) + row < options.size()) {
            cursor = start(bounds, options.size()) + row;
            toggle.accept(options.get(cursor));
        }
    }

    boolean key(Rect bounds, int key, int scanCode, int modifiers, Consumer<String> toggle) {
        int visible = rows(bounds);
        int start = start(bounds, options.size());
        if (visible == 0 || options.isEmpty()) {
            return search.keyPressed(key, scanCode, modifiers);
        }
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
            cursor =
                    cursor < 0
                            ? start
                            : Mth.clamp(
                                    cursor + (key == GLFW.GLFW_KEY_UP ? -1 : 1),
                                    0,
                                    options.size() - 1);
            offset = Mth.clamp(start, Math.max(0, cursor - visible + 1), cursor);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            cursor = Math.max(start, cursor);
            toggle.accept(options.get(cursor));
            return true;
        }
        return search.keyPressed(key, scanCode, modifiers);
    }

    void render(
            GuiGraphics graphics,
            Font font,
            TextMeasure measure,
            Rect bounds,
            Set<String> selected,
            Set<String> eligible,
            Component empty,
            int mouseX,
            int mouseY,
            float partialTick) {
        if (bounds.isEmpty()) {
            return;
        }
        VanillaUi.panel(graphics, bounds);
        placeSearch(bounds);
        search.render(graphics, mouseX, mouseY, partialTick);
        if (options.isEmpty()) {
            graphics.drawString(
                    font,
                    TextFit.ellipsize(
                            empty.getString(), Math.max(1, bounds.width() - 2 * PAD), measure),
                    bounds.x() + PAD,
                    bounds.y() + PAD + SEARCH + 2,
                    VanillaUi.TEXT,
                    false);
            return;
        }
        int visible = rows(bounds);
        int first = start(bounds, options.size());
        int right = bounds.right() - (options.size() > visible ? 9 : PAD);
        int x = bounds.x() + PAD;
        String hovered = null;
        for (int i = 0; i < Math.min(visible, options.size() - first); i++) {
            int index = first + i;
            String ore = options.get(index);
            int y = bounds.y() + PAD + SEARCH + i * ROW;
            boolean hover = mouseX >= x && mouseX < right && mouseY >= y && mouseY < y + ROW;
            if (hover) hovered = ore;
            if (index == cursor || hover) {
                graphics.fill(x, y, right, y + ROW, 0xFFA8B9CE);
            }
            Rect check = new Rect(x + 2, y + 3, 10, 10);
            VanillaUi.inset(graphics, check, eligible.contains(ore) ? 0xFFE9E9E9 : 0xFFC1C1C1);
            if (selected.contains(ore)) {
                int px = check.x() + 2;
                int py = check.y() + 5;
                graphics.fill(px, py, px + 2, py + 2, 0xFF1F5C2E);
                graphics.fill(px + 1, py + 1, px + 3, py + 3, 0xFF1F5C2E);
                for (int p = 0; p < 5; p++) {
                    graphics.fill(px + 2 + p, py + 1 - p, px + 3 + p, py + 3 - p, 0xFF1F5C2E);
                }
            }
            int labelX = check.right() + 5;
            graphics.drawString(
                    font,
                    TextFit.ellipsize(
                            SurveyText.blockName(ore).getString(),
                            Math.max(1, right - labelX - 1),
                            measure),
                    labelX,
                    y + (ROW - font.lineHeight) / 2 + 1,
                    eligible.contains(ore) ? VanillaUi.TEXT : VanillaUi.TEXT_DIM,
                    false);
        }
        if (options.size() > visible) {
            int track = visible * ROW;
            int thumb = Math.max(8, track * visible / options.size());
            int y = bounds.y() + PAD + SEARCH;
            int thumbY = y + (track - thumb) * first / (options.size() - visible);
            graphics.fill(right + 1, y, right + 5, y + track, 0xFF8B8B8B);
            graphics.fill(right + 1, thumbY, right + 5, thumbY + thumb, 0xFFE9E9E9);
        }
        if (hovered != null) {
            Component label = Component.literal(hovered);
            if (!eligible.contains(hovered)) {
                label = label.copy().append(" — ").append(SurveyText.text("focus.unavailable"));
            }
            graphics.renderTooltip(font, label, mouseX, mouseY);
        }
    }
}
