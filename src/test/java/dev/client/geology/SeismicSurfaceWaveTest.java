package dev.client.geology;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SeismicSurfaceWaveTest {
    @Test
    void sameDebrisMovesOutwardThroughoutTheImpact() {
        assertEquals(2.0D, SeismicSurfaceWave.radius(0), 1.0E-9D);
        for (double age = 0.25D; age <= SeismicSurfaceWave.DURATION; age += 0.25D) {
            double previous = SeismicSurfaceWave.radius(age - 0.25D);
            double current = SeismicSurfaceWave.radius(age);
            assertTrue(current > previous);
            assertTrue(current - previous < 0.26D);
        }
        assertEquals(10.1D, SeismicSurfaceWave.radius(SeismicSurfaceWave.DURATION), 1.0E-9D);
    }
}
