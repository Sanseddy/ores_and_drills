package dev.drill.custom;

import static org.junit.jupiter.api.Assertions.*;

import dev.drill.custom.CustomDrillGeometry.Offset;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

class CustomDrillGeometryTest {
    @Test
    void asymmetricBodyIsUniqueInAllCardinalFacings() {
        int[][] fronts = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        int[][] oppositeCorners = {{4, 1, 2}, {-2, 1, 4}, {-4, 1, -2}, {2, 1, -4}};
        for (int i = 0; i < fronts.length; i++) {
            var cells = new HashSet<Offset>();
            for (int x = 0; x < 5; x++) {
                for (int y = 0; y < 2; y++) {
                    for (int z = 0; z < 3; z++) {
                        assertTrue(
                                cells.add(
                                        CustomDrillGeometry.rotate(
                                                fronts[i][0], fronts[i][1], x, y, z)));
                    }
                }
            }
            assertEquals(30, cells.size());
            var c = oppositeCorners[i];
            assertEquals(
                    new Offset(c[0], c[1], c[2]),
                    CustomDrillGeometry.rotate(fronts[i][0], fronts[i][1], 4, 1, 2));
        }
    }

    @Test
    void portsHaveOneCellOnEachFaceAndEvenWidthsAreDeterministic() {
        Offset[] wide = {
            new Offset(2, 0, 0),
            new Offset(2, 0, 2),
            new Offset(0, 0, 1),
            new Offset(4, 0, 1),
            new Offset(2, 1, 1),
            new Offset(2, 0, 1)
        };
        for (int i = 0; i < wide.length; i++)
            assertEquals(wide[i], CustomDrillGeometry.port(5, 3, 2, i));
        assertEquals(new Offset(0, 1, 0), CustomDrillGeometry.port(2, 2, 2, 4));
        assertThrows(IllegalArgumentException.class, () -> CustomDrillGeometry.port(2, 2, 2, 6));
    }

    @Test
    void permitsOffCenterPortsOnTheChosenFaceOnly() {
        assertTrue(CustomDrillGeometry.onFace(5, 3, 2, 1, new Offset(4, 1, 2)));
        assertTrue(CustomDrillGeometry.onFace(5, 3, 2, 2, new Offset(0, 1, 0)));
        assertTrue(CustomDrillGeometry.onFace(5, 3, 2, 0, new Offset(3, 1, 0)));
        assertTrue(CustomDrillGeometry.onFace(5, 3, 2, 5, new Offset(4, 0, 2)));
        assertFalse(CustomDrillGeometry.onFace(5, 3, 2, 1, new Offset(4, 1, 1)));
        assertFalse(CustomDrillGeometry.onFace(5, 3, 2, 4, new Offset(4, 2, 2)));
        assertFalse(CustomDrillGeometry.onFace(5, 3, 2, 0, new Offset(-1, 1, 0)));
        assertFalse(CustomDrillGeometry.onFace(5, 3, 2, 1, new Offset(5, 1, 2)));
    }

    @Test
    void legacyCenteredPortsAreValidForEveryDimensionAndFace() {
        for (int w = 1; w <= 7; w++)
            for (int d = 1; d <= 7; d++)
                for (int h = 1; h <= 4; h++)
                    for (int face = 0; face < 6; face++)
                        assertTrue(
                                CustomDrillGeometry.onFace(
                                        w, d, h, face, CustomDrillGeometry.port(w, d, h, face)));
    }

    @Test
    void rejectsUnsupportedDimensions() {
        assertTrue(CustomDrillGeometry.supportsBody(1, 1, 1));
        assertTrue(CustomDrillGeometry.supportsBody(7, 7, 4));
        assertFalse(CustomDrillGeometry.supportsBody(8, 3, 1));
        assertFalse(CustomDrillGeometry.supportsBody(2, 8, 1));
        assertFalse(CustomDrillGeometry.supportsBody(2, 3, 0));
    }
}
