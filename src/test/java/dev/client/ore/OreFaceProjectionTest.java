package dev.client.ore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.client.ore.speck.ArgbImage;
import dev.client.ore.speck.OreSpeckAnalysis;
import dev.client.ore.speck.OreSpeckLayout;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class OreFaceProjectionTest {
    @Test
    void croppedRectangularSpriteAndRotatedUvsKeepTheActualModelSilhouette() {
        int[] pixels = new int[24 * 16];
        Arrays.fill(pixels, 0xFFFF00FF);
        for (int y = 0; y < 16; y++) {
            for (int x = 4; x < 20; x++) {
                pixels[y * 24 + x] = y < 8 ? 0xFF123456 : 0xFFABCDEF;
            }
        }
        var image = new ArgbImage(24, 16, pixels);
        var rectangle =
                new OreFaceProjection(
                        v(.25, .25, 4.0 / 24, 1, .6), v(.75, .25, 4.0 / 24, 0, .6),
                        v(.75, .75, 20.0 / 24, 0, .6), v(.25, .75, 20.0 / 24, 1, .6));
        var surface = OreFaceProjection.layered(List.of(rectangle.sample(image, 16)), 16);
        assertTrue(surface.opaqueOnGeometry());
        assertEquals(0, surface.image().get(1, 8));
        assertEquals(0xFFABCDEF, surface.image().get(5, 6));
        assertEquals(0xFF123456, surface.image().get(10, 6));
        assertEquals(64, count(surface.image()));
    }

    @Test
    void blendsOverlappingModelLayersByDepthButKeepsTransparentMissesSeparate() {
        var back = new ArgbImage(2, 2, new int[] {0xFF004040, 0xFF004040, 0xFF004040, 0xFF004040});
        var decal = new ArgbImage(2, 2, new int[] {0x80FFFFFF, 0x00000000, 0x00000000, 0x00000000});
        var projected =
                OreFaceProjection.layered(
                        List.of(plane(.9).sample(decal, 16), plane(.2).sample(back, 16)), 16);
        assertTrue(projected.opaqueOnGeometry());
        assertEquals(ArgbImage.blend(0xFF004040, 0x80FFFFFF), projected.image().get(1, 1));
        assertEquals(0xFF004040, projected.image().get(12, 12));
        assertFalse(
                OreFaceProjection.layered(List.of(plane(.9).sample(decal, 16)), 16)
                        .opaqueOnGeometry());
    }

    @Test
    void modelGapsDoNotTurnAnOpaqueMineralIntoPaintOrFillHolesDuringGrowth() {
        int[] pixels = new int[256];
        for (int y = 4; y < 12; y++) {
            for (int x = 4; x < 12; x++) pixels[y * 16 + x] = x < 8 ? 0xFF0D7A81 : 0xFF65FFE8;
        }
        var image = new ArgbImage(16, 16, pixels);
        assertEquals(
                OreSpeckAnalysis.Source.OVERLAY,
                OreSpeckAnalysis.analyze(image, null, 16).source());
        var solid = OreSpeckAnalysis.analyze(image, null, 16, true);
        assertEquals(OreSpeckAnalysis.Source.PROCEDURAL, solid.source());
        var varied = new HashSet<String>();
        for (int v = 0; v < 12; v++) {
            var layout = OreSpeckLayout.planVariant(solid, 42L + v, 1.6D, v);
            var depleted = layout.renderOreForStage(4);
            var full = layout.renderOreForStage(9);
            assertEquals(21, count(depleted));
            assertEquals(64, count(full));
            for (int i = 0; i < pixels.length; i++) {
                assertEquals(pixels[i] != 0, full.pixels()[i] != 0);
                assertTrue(depleted.pixels()[i] == 0 || full.pixels()[i] == depleted.pixels()[i]);
            }
            varied.add(Arrays.toString(full.pixels()));
        }
        assertEquals(12, varied.size());
    }

    private static long count(ArgbImage image) {
        return Arrays.stream(image.pixels()).filter(pixel -> ArgbImage.alpha(pixel) != 0).count();
    }

    private static OreFaceProjection plane(double z) {
        return new OreFaceProjection(
                v(0, 0, 0, 0, z), v(1, 0, 1, 0, z), v(1, 1, 1, 1, z), v(0, 1, 0, 1, z));
    }

    private static OreFaceProjection.Vertex v(double x, double y, double u, double v, double z) {
        return new OreFaceProjection.Vertex(x, y, u, v, z);
    }
}
