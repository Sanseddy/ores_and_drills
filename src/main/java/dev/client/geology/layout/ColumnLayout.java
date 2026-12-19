package dev.client.geology.layout;

import java.util.ArrayList;
import java.util.List;

/**
 * A vertical stack of items in a fixed area that scrolls when the items are taller than the area.
 * Items keep their natural height and the caller clips visible portions to the viewport.
 */
public final class ColumnLayout {
    private ColumnLayout() {}

    /**
     * @param items each item's rectangle after scrolling (may lie outside the area)
     * @param visible whether any part of each item intersects the viewport
     * @param scroll the clamped scroll offset actually applied
     */
    public record Result(
            List<Rect> items, boolean[] visible, int contentHeight, int scroll, int maxScroll) {}

    public static Result compute(Rect area, int[] heights, int gap, int requestedScroll) {
        int content = 0;
        for (int height : heights) {
            if (height > 0) {
                content += height + (content > 0 ? gap : 0);
            }
        }
        int maxScroll = Math.max(0, content - area.height());
        int scroll = Math.max(0, Math.min(maxScroll, requestedScroll));
        List<Rect> items = new ArrayList<>(heights.length);
        boolean[] visible = new boolean[heights.length];
        int y = area.y() - scroll;
        boolean placed = false;
        for (int i = 0; i < heights.length; i++) {
            int height = Math.max(0, heights[i]);
            if (height > 0 && placed) {
                y += gap;
            }
            Rect item = new Rect(area.x(), y, area.width(), height);
            items.add(item);
            visible[i] = area.overlaps(item);
            y += height;
            placed |= height > 0;
        }
        return new Result(List.copyOf(items), visible, content, scroll, maxScroll);
    }

    /** Splits a row into {@code count} equal cells separated by {@code gap}. */
    public static List<Rect> row(Rect area, int count, int gap) {
        List<Rect> cells = new ArrayList<>(count);
        int width = Math.max(0, (area.width() - gap * (count - 1)) / Math.max(1, count));
        for (int i = 0; i < count; i++) {
            int x = area.x() + i * (width + gap);
            int cellWidth = i == count - 1 ? area.right() - x : width;
            cells.add(new Rect(x, area.y(), cellWidth, area.height()));
        }
        return cells;
    }
}
