package dev.client.geology;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.client.geology.lidar.LidarRenderer;
import dev.world.geology.lidar.LidarCoverage;
import java.util.List;
import org.junit.jupiter.api.Test;

class SeismicScanPresentationTest {
    @Test
    void wideArchiveDoesNotZoomOutTheCurrentPreciseSurvey() {
        var archive = List.of(new LidarCoverage(0, 70, 4096, 70, -59, false, 4, 100));
        assertEquals(192.0D, SeismicScanPresentation.frameRadius(192, 0, 70, archive));
        assertEquals(4096.0D, SeismicScanPresentation.frameRadius(0, 0, 70, archive));
    }

    @Test
    void caveOnlyDoesNotHideOreWhenThereIsNoCaveLayer() {
        var caves = LidarRenderer.Mode.CAVES;
        assertEquals(LidarRenderer.Mode.BOTH, SeismicScanPresentation.displayMode(caves, false));
        assertEquals(caves, SeismicScanPresentation.displayMode(caves, true));
    }
}
