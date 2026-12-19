package dev.client.geology.lidar;

/** Interpolates committed radii between frames without predicting points the client lacks. */
final class LidarFrontMotion {
    private static final float BLEND_TICKS = 3.0F;
    private double from;
    private double target;
    private float since;

    void reset(float now) {
        from = 0.0D;
        target = 0.0D;
        since = now;
    }

    double advance(double committed, float now) {
        if (now < since || committed < target) {
            reset(now);
        }
        double current = from + (target - from)
                * Math.clamp((now - since) / BLEND_TICKS, 0.0F, 1.0F);
        if (committed != target) {
            from = current;
            target = committed;
            since = now;
        }
        return current;
    }
}
