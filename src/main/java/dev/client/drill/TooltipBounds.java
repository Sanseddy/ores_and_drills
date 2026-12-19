package dev.client.drill;

/** Screen-space layout for diagnostic tooltips; independent of the client renderer. */
final class TooltipBounds {
    private static final int EDGE = 8;
    private static final int MAX_WIDTH = 260;

    private TooltipBounds() {}

    static int maxWidth(int screenWidth) {
        return Math.max(0, Math.min(MAX_WIDTH, screenWidth - EDGE * 2));
    }

    static int maxLines(int height) {
        return Math.max(0, (height - EDGE * 2 - 2) / 10);
    }

    static int x(int width, int cursor, int contentWidth) {
        int right = cursor + 12;
        int left = cursor - 12 - contentWidth;
        return fit(width, right + contentWidth + EDGE <= width ? right : left, contentWidth);
    }

    static int fit(int screenSize, int proposed, int contentSize) {
        return Math.clamp(proposed, EDGE, Math.max(EDGE, screenSize - EDGE - contentSize));
    }
}
