package dev.client.geology;

import dev.client.geology.lidar.LidarRenderer;
import dev.world.geology.lidar.LidarCoverage;
import java.util.List;

/** Display choices for the embedded station view; the saved cloud itself is unchanged. */
final class SeismicScanPresentation {
    private SeismicScanPresentation() {}

    static double frameRadius(int scanRadius, double x, double z, List<LidarCoverage> coverage) {
        if (scanRadius > 0) {
            // A previous 4096-block survey must not zoom a new 192-block survey out 21 times.
            return Math.max(16.0D, scanRadius);
        }
        double radius = 64.0D;
        for (LidarCoverage patch : coverage) {
            radius = Math.max(radius, Math.hypot(patch.x() - x, patch.z() - z) + patch.radius());
        }
        return radius;
    }

    static LidarRenderer.Mode displayMode(LidarRenderer.Mode requested, boolean cavesAvailable) {
        return !cavesAvailable && requested == LidarRenderer.Mode.CAVES
                ? LidarRenderer.Mode.BOTH
                : requested;
    }
}
