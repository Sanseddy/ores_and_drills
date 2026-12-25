package dev.world.geology.exploration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class PrecisionSeismicStrokeTest {
    @Test
    void modelSoleReachesBothFullAndSlabSurfaces() throws Exception {
        try (var stream =
                        getClass()
                                .getResourceAsStream(
                                        "/assets/ores_and_drills/models/block/precision_seismic_emitter.json");
                var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            var elements =
                    JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("elements");
            double lowest = 32;
            for (var element : elements) {
                lowest =
                        Math.min(
                                lowest,
                                element.getAsJsonObject()
                                        .getAsJsonArray("from")
                                        .get(1)
                                        .getAsDouble());
            }
            assertEquals(lowest / 16.0D, PrecisionSeismicStroke.REST_SOLE);
            for (double surface : new double[] {0, -0.5D}) {
                assertEquals(surface, lowest / 16.0D - PrecisionSeismicStroke.travelTo(surface));
            }
        }
    }

    @Test
    void recoilStartsAfterContactAndCannotDriveTheSoleBelowTheGround() {
        assertEquals(0.0D, PrecisionSeismicStroke.recoil(PrecisionSeismicStroke.CONTACT));
        assertTrue(PrecisionSeismicStroke.recoil(PrecisionSeismicStroke.CONTACT + 0.9D) > 0.04D);
        for (double phase = 0.0D; phase <= PrecisionSeismicStroke.PERIOD; phase += 0.05D) {
            double rebound = PrecisionSeismicStroke.recoil(phase);
            double descent =
                    PrecisionSeismicStroke.REST_SOLE * PrecisionSeismicStroke.fraction(phase);
            assertTrue(rebound >= 0.0D && rebound <= 0.067D);
            assertTrue(Math.max(0.0D, descent - rebound) <= PrecisionSeismicStroke.REST_SOLE);
        }
        assertEquals(0.0D, PrecisionSeismicStroke.recoil(PrecisionSeismicStroke.CONTACT + 3.5D));
    }

    @Test
    void strokeHoldsContactAtTheSoundTickAndRetractsBeforeNextPulse() {
        assertEquals(0.0D, PrecisionSeismicStroke.fraction(0.0D));
        assertTrue(PrecisionSeismicStroke.fraction(2.5D) < 1.0D);
        assertEquals(1.0D, PrecisionSeismicStroke.fraction(PrecisionSeismicStroke.CONTACT));
        assertEquals(1.0D, PrecisionSeismicStroke.fraction(PrecisionSeismicStroke.CONTACT + 0.5D));
        assertEquals(0.0D, PrecisionSeismicStroke.fraction(PrecisionSeismicStroke.PERIOD));
    }
}
