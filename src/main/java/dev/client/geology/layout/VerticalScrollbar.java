package dev.client.geology.layout;

/** Shared drawing and hit-test geometry for a scrollbar beside a clipped column. */
public record VerticalScrollbar(Rect track, Rect thumb, int maxScroll) {
    public static final int WIDTH = 5;

    public static VerticalScrollbar forArea(Rect area, int scroll, int maxScroll) {
        int height = area.height();
        Rect track = new Rect(area.right() - WIDTH, area.y(), WIDTH, height);
        int size =
                maxScroll <= 0
                        ? height
                        : Math.min(height, Math.max(12, height * height / (height + maxScroll)));
        int travel = height - size;
        int offset =
                maxScroll <= 0
                        ? 0
                        : (int)
                                Math.round(
                                        travel
                                                * (double) Math.clamp(scroll, 0, maxScroll)
                                                / maxScroll);
        return new VerticalScrollbar(
                track, new Rect(track.x(), track.y() + offset, WIDTH, size), maxScroll);
    }

    public int scrollAt(double thumbTop) {
        int travel = track.height() - thumb.height();
        if (maxScroll <= 0 || travel <= 0) {
            return 0;
        }
        double fraction = Math.clamp((thumbTop - track.y()) / travel, 0.0D, 1.0D);
        return (int) Math.round(fraction * maxScroll);
    }
}
