package dev.client.ore.speck;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.world.level.levelgen.OreVisualStages;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OreTextureSynthesisTest {
    @Test
    void nestedContoursBecomeDistinctGrainsWithoutChangingThePaletteHistogram() {
        for (int size : new int[] {16, 32}) {
            int[] pixels = new int[size * size];
            int[] palette = {0xFF403020, 0xFFA09080, 0xFF605040};
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int ring = Math.min(Math.min(x, size - 1 - x), Math.min(y, size - 1 - y));
                    pixels[y * size + x] = palette[(ring / 2) % palette.length];
                }
            }
            ArgbImage source = new ArgbImage(size, size, pixels);
            int[] expected = pixels.clone();
            Arrays.sort(expected);
            int[][] copies = new int[12][];
            for (int variant = 0; variant < copies.length; variant++) {
                ArgbImage result = OreTextureSynthesis.synthesize(source, 87L, variant);
                copies[variant] = result.pixels();
                assertArrayEquals(
                        result.pixels(),
                        OreTextureSynthesis.synthesize(source, 87L, variant).pixels());
                int[] histogram = result.pixels().clone();
                Arrays.sort(histogram);
                assertArrayEquals(expected, histogram);
                assertTrue(longestBrightRim(result) <= 3 * size / 16);
                for (int other = 0; other < variant; other++) {
                    int difference = 0;
                    for (int i = 0; i < pixels.length; i++) {
                        if (copies[other][i] != result.pixels()[i]) difference++;
                    }
                    assertTrue(
                            difference >= pixels.length * 0.30D, "Reused almost identical grain");
                }
            }
        }
    }

    @Test
    void fixingLongHorizontalAndVerticalRimLinesDoesNotRecolorThem() {
        int n = 16;
        int[] pixels = new int[n * n];
        Arrays.fill(pixels, 0xFF512C22);
        for (int k = 1; k < n - 1; k++) {
            pixels[n + k] = 0xFFBAA799;
            pixels[k * n + n - 1] = 0xFFBAA799;
        }
        ArgbImage original = new ArgbImage(n, n, pixels);
        ArgbImage fixed = OreCrystalGrain.removeStraightRim(original, 123L);
        assertTrue(longestBrightRim(original) >= 12);
        assertTrue(longestBrightRim(fixed) <= 3);
        int[] expected = original.pixels().clone();
        int[] actual = fixed.pixels().clone();
        Arrays.sort(expected);
        Arrays.sort(actual);
        assertArrayEquals(expected, actual);
    }

    private static int longestBrightRim(ArgbImage image) {
        int size = image.width();
        int threshold = OreCrystalGrain.brightThreshold(image.pixels());
        int max = 0;
        for (int axis = 0; axis < 2; axis++) {
            for (int lane = 0; lane < size; lane++) {
                if (Math.min(lane, size - lane - 1) >= size / 8) continue;
                int run = 0;
                for (int k = 0; k < size; k++) {
                    int color = axis == 0 ? image.get(k, lane) : image.get(lane, k);
                    run = OreCrystalGrain.light(color) >= threshold ? run + 1 : 0;
                    max = Math.max(run, max);
                }
            }
        }
        return max;
    }

    @Test
    void repeatsSourceColorsAndBuildsDifferentDeterministicPatterns() {
        int[] pixels = new int[16 * 16];
        int[] palette = {0xFF413A32, 0xFF51473B, 0xFF625444, 0xFF796550};
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                pixels[y * 16 + x] = palette[((x / 2 + y / 3) ^ (x / 5)) % palette.length];
            }
        }
        ArgbImage source = new ArgbImage(16, 16, pixels);
        Set<Integer> original = new HashSet<>();
        for (int pixel : pixels) {
            original.add(pixel);
        }
        Set<String> patterns = new HashSet<>();
        for (int seed = 0; seed < 8; seed++) {
            ArgbImage result = OreTextureSynthesis.synthesize(source, seed);
            assertNotSame(source, result);
            assertArrayEquals(
                    result.pixels(), OreTextureSynthesis.synthesize(source, seed).pixels());
            for (int pixel : result.pixels()) {
                assertTrue(original.contains(pixel));
            }
            patterns.add(Arrays.toString(result.pixels()));
        }
        assertTrue(patterns.size() > 1);
    }

    @Test
    void preservesFramedAndTransparentTextures() {
        int[] framed = new int[16 * 16];
        Arrays.fill(framed, 0xFF202020);
        for (int y = 1; y < 15; y++) {
            Arrays.fill(framed, y * 16 + 1, y * 16 + 15, 0xFFDDDDDD);
        }
        ArgbImage source = new ArgbImage(16, 16, framed);
        assertSame(source, OreTextureSynthesis.synthesize(source, 7L));
        framed[0] = 0;
        assertSame(source, OreTextureSynthesis.synthesize(source, 7L));
    }

    @Test
    void supportsThirtyTwoPixelTexturesWithoutIntroducingColors() {
        int[] pixels = new int[32 * 32];
        int[] palette = {0xFF413A32, 0xFF51473B, 0xFF625444, 0xFF796550};
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                pixels[y * 32 + x] = palette[((x / 4 + y / 6) ^ (x / 10)) % palette.length];
            }
        }
        ArgbImage source = new ArgbImage(32, 32, pixels);
        ArgbImage result = OreTextureSynthesis.synthesize(source, 3L);
        assertNotSame(source, result);
        assertArrayEquals(result.pixels(), OreTextureSynthesis.synthesize(source, 3L).pixels());
        Set<Integer> original = new HashSet<>();
        for (int pixel : pixels) {
            original.add(pixel);
        }
        for (int pixel : result.pixels()) {
            assertTrue(original.contains(pixel));
        }
    }

    @Test
    void changingSourceColorsDoesNotChangeTheExposureMask() {
        int[] first = new int[16 * 16];
        int[] second = new int[first.length];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int shade = ((x / 2 + y / 3) ^ (x / 5)) % 4;
                first[y * 16 + x] = 0xFF403020 + shade * 0x080808;
                second[y * 16 + x] = 0xFF205030 + shade * 0x080808;
            }
        }
        OreSpeckAnalysis a = OreSpeckAnalysis.analyze(new ArgbImage(16, 16, first), null);
        OreSpeckAnalysis b = OreSpeckAnalysis.analyze(new ArgbImage(16, 16, second), null);
        OreSpeckLayout layoutA = OreSpeckLayout.planVariant(a, 42L, 1.6D, 1);
        OreSpeckLayout layoutB = OreSpeckLayout.planVariant(b, 42L, 1.6D, 1);
        for (int stage = 0; stage < OreVisualStages.COUNT; stage++) {
            int[] pixelsA = layoutA.renderOreForStage(stage).pixels();
            int[] pixelsB = layoutB.renderOreForStage(stage).pixels();
            for (int index = 0; index < first.length; index++) {
                assertTrue((pixelsA[index] == 0) == (pixelsB[index] == 0));
            }
        }
    }
}
