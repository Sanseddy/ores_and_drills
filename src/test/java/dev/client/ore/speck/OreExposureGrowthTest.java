package dev.client.ore.speck;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.world.level.levelgen.OreVisualStages;
import java.util.ArrayDeque;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class OreExposureGrowthTest {
    @Test
    void everyFaceKeepsExactStageCoverageAtBothResolutions() {
        int[] fractions = {5, 9, 15, 23, 33, 45, 58, 72, 86, 100};
        for (int size : new int[] {16, 32}) {
            for (int variant = 0; variant < 12; variant++) {
                OreExposure growth = new OreExposure(face(size), 20261219L + variant, variant);
                for (int stage = 0; stage < OreVisualStages.COUNT; stage++) {
                    int visible =
                            (int)
                                    Arrays.stream(growth.render(stage).pixels())
                                            .filter(p -> p != 0)
                                            .count();
                    assertEquals(Math.round(size * size * fractions[stage] / 100.0D), visible);
                }
            }
        }
    }

    @Test
    void plateAndBranchNeverGrowDetachedPixels() {
        for (int size : new int[] {16, 32}) {
            for (int variant : new int[] {0, 2, 3}) {
                for (int seed = 0; seed < 4; seed++) {
                    OreExposure growth = new OreExposure(face(size), seed, variant);
                    for (int stage = 0; stage < OreVisualStages.COUNT; stage++) {
                        assertEquals(1, components(growth.render(stage)));
                    }
                }
            }
        }
    }

    @Test
    void pocketAndEdgeVariantsDoNotCollapseToTheSameCentralBlob() {
        for (int size : new int[] {16, 32}) {
            OreExposure pockets = new OreExposure(face(size), 42L, 1);
            assertTrue(components(pockets.render(0)) >= 2);
            ArgbImage edge = new OreExposure(face(size), 42L, 3).render(0);
            boolean touchesRim = false;
            for (int i = 0; i < size; i++) {
                touchesRim |=
                        edge.get(i, 0) != 0
                                || edge.get(i, size - 1) != 0
                                || edge.get(0, i) != 0
                                || edge.get(size - 1, i) != 0;
            }
            assertTrue(touchesRim);
        }
    }

    private static ArgbImage face(int size) {
        int[] pixels = new int[size * size];
        Arrays.fill(pixels, 0xFFA98860);
        return new ArgbImage(size, size, pixels);
    }

    private static int components(ArgbImage image) {
        int width = image.width();
        int[] data = image.pixels();
        boolean[] seen = new boolean[data.length];
        int components = 0;
        int[] dx = {1, 0, -1, 0};
        int[] dy = {0, 1, 0, -1};
        var queue = new ArrayDeque<Integer>();
        for (int i = 0; i < data.length; i++) {
            if (data[i] == 0 || seen[i]) continue;
            components++;
            seen[i] = true;
            queue.add(i);
            while (!queue.isEmpty()) {
                int next = queue.removeFirst();
                for (int d = 0; d < dx.length; d++) {
                    int x = next % width + dx[d];
                    int y = next / width + dy[d];
                    if (x < 0 || x >= width || y < 0 || y >= image.height()) continue;
                    int at = y * width + x;
                    if (data[at] == 0 || seen[at]) continue;
                    seen[at] = true;
                    queue.add(at);
                }
            }
        }
        return components;
    }
}
