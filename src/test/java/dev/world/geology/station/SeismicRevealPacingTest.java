package dev.world.geology.station;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SeismicRevealPacingTest {
    @Test
    void lateResultsUseEqualStepsWithoutSkippingWhenThePulseHasAlreadyFinished() {
        double displayed = 0.0D;
        for (int tick = 1; tick < 60; tick++) {
            displayed = SeismicStationBlockEntity.nextReveal(displayed, 0.7D, 42, 42);
            assertEquals(tick * 0.7D, displayed, 1.0E-9D);
        }
        assertEquals(
                Double.MAX_VALUE, SeismicStationBlockEntity.nextReveal(displayed, 0.7D, 42, 42));
    }

    @Test
    void requestedDistanceCannotOutrunPhysicalPulseOrAccumulateAfterBacklog() {
        assertEquals(11.25D, SeismicStationBlockEntity.nextReveal(10.75D, 0.75D, 11.25D, 42));
        assertEquals(11.5D, SeismicStationBlockEntity.nextReveal(10.75D, 0.75D, 42, 42));
    }

    @Test
    void menuPreservesSubBlockStepsWithoutExceedingCommittedDistance() {
        double last = 0.0D;
        for (int n = 1; n <= 100; n++) {
            double committed = n * 0.19D;
            int encoded = SeismicStationMenu.encodeFront(committed, 192);
            double distance = SeismicStationMenu.decodeFront((short) encoded, 192);
            assertTrue(distance > last && distance <= committed);
            assertTrue(committed - distance < 0.006D);
            last = distance;
        }
        assertEquals(
                8192.0D,
                SeismicStationMenu.decodeFront(
                        (short) SeismicStationMenu.encodeFront(8192, 8192), 8192));
    }
}
