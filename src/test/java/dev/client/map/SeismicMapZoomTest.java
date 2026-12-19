package dev.client.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SeismicMapZoomTest {
    @Test
    void scalesInBothDirections() {
        assertEquals(11, SeismicMapPoint.iconSize(1.0));
        assertTrue(SeismicMapPoint.iconSize(0.75) < SeismicMapPoint.iconSize(1.0));
        assertTrue(SeismicMapPoint.iconSize(1.5) > SeismicMapPoint.iconSize(1.0));
    }

    @Test
    void tinyAndLargeZoomStayLegibleAndBounded() {
        assertEquals(5, SeismicMapPoint.iconSize(0.01));
        assertEquals(25, SeismicMapPoint.iconSize(100.0));
        assertEquals(11, SeismicMapPoint.iconSize(Double.NaN));
    }
}
