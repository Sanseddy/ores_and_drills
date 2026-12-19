package dev.world.geology.exploration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

class ExplorationDrillDiagnosticTest {
    @Test
    void reasonsRoundTripAndUnknownIdsNeverLookLikeActiveDrilling() {
        var ids = new HashSet<Integer>();
        for (var reason : ExplorationDrillDiagnostic.values()) {
            assertTrue(ids.add(reason.id()));
            assertEquals(reason, ExplorationDrillDiagnostic.byId(reason.id()));
        }
        assertEquals(ExplorationDrillDiagnostic.UNKNOWN_END, ExplorationDrillDiagnostic.byId(-1));
        assertEquals(ExplorationDrillDiagnostic.UNKNOWN_END, ExplorationDrillDiagnostic.byId(999));
        assertFalse(ExplorationDrillDiagnostic.WAIT_CHUNK.finished());
        assertFalse(ExplorationDrillDiagnostic.WAIT_ENERGY.finished());
        assertTrue(ExplorationDrillDiagnostic.STOPPED.finished());
        assertTrue(ExplorationDrillDiagnostic.DEPTH_LIMIT.finished());
    }
}
