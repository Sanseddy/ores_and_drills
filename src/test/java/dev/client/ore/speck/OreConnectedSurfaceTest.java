package dev.client.ore.speck;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

class OreConnectedSurfaceTest {
    @Test
    void allStagesJoinOnBothAxesAndKeepCoverageWithNoColorOrAlphaSeam() {
        int[] coverage = {5, 9, 15, 23, 33, 45, 58, 72, 86, 100};
        for (int n : new int[] {16, 32}) {
            int[] pixels = new int[n * n];
            for (int i = 0; i < pixels.length; i++) pixels[i] = 0xff904020 + (i % 23) * 0x010101;
            var analysis = OreSpeckAnalysis.solidSurface(new ArgbImage(n, n, pixels), n);
            var variants = OreSpeckLayout.connectedVariants(analysis, 41);
            assertEquals(12, variants.size());
            var distinct = new HashSet<String>();
            for (int stage = 0; stage < coverage.length; stage++) {
                for (int v = -9; v < 9; v++)
                    for (int u = -9; u < 9; u++) {
                        int i = OreSpeckLayout.connectedVariantFor(u, v, -38, 3);
                        int rt = OreSpeckLayout.connectedVariantFor(u + 1, v, -38, 3);
                        int dn = OreSpeckLayout.connectedVariantFor(u, v + 1, -38, 3);
                        var a = variants.get(i).renderOreForStage(stage);
                        var b = variants.get(rt).renderOreForStage(stage);
                        var c = variants.get(dn).renderOreForStage(stage);
                        for (int j = 0; j < n; j++) {
                            assertEquals(a.get(n - 1, j), b.get(0, j));
                            assertEquals(a.get(j, n - 1), c.get(j, 0));
                        }
                        assertEquals(
                                Math.round(n * n * coverage[stage] / 100.0),
                                Arrays.stream(a.pixels()).filter(color -> color != 0).count());
                        if (stage == 5) distinct.add(Arrays.toString(a.pixels()));
                    }
            }
            assertEquals(12, distinct.size());
        }
    }

    @Test
    void connectedGrainKeepsSourceColorsWithoutCreatingBorderShades() {
        int[] palette = {0xff706900, 0xffaaa400, 0xffe6d91c, 0xfffaff78};
        int[] original = new int[256];
        for (int i = 0; i < original.length; i++) original[i] = palette[i % palette.length];
        var face = new ArgbImage(16, 16, original);
        var grain = OreContinuousGrain.build(face, 902, 4, 3);
        assertEquals(60, grain.width());
        assertEquals(45, grain.height());
        for (int color : palette) {
            assertEquals(
                    675, Arrays.stream(grain.pixels()).filter(pixel -> pixel == color).count());
        }
        var same = OreContinuousGrain.build(face, 902, 4, 3);
        var other = OreContinuousGrain.build(face, 903, 4, 3);
        assertTrue(Arrays.equals(grain.pixels(), same.pixels()));
        assertTrue(!Arrays.equals(grain.pixels(), other.pixels()));
    }

    @Test
    void cutoutFacesKeepTheirOwnSilhouetteRatherThanJoiningOpaqueEdges() {
        int[] pixels = new int[256];
        Arrays.fill(pixels, 0xff987654);
        pixels[0] = 0;
        var analysis = OreSpeckAnalysis.solidSurface(new ArgbImage(16, 16, pixels), 16);
        assertTrue(OreSpeckLayout.connectedVariants(analysis, 1).isEmpty());
    }
}
