package dev.client.ore.speck;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OreSpeckAnalysisTest {
    @Test
    void countsSpecksOfEachTypeOnTheOriginalTexture() {
        OreSpeckAnalysis analysis = SpeckTestTextures.exampleAnalysis();

        assertEquals(11, analysis.total());
        assertEquals(5, analysis.count(OreSpeckType.TYPE_1));
        assertEquals(3, analysis.count(OreSpeckType.TYPE_2));
        assertEquals(2, analysis.count(OreSpeckType.TYPE_3));
        assertEquals(1, analysis.count(OreSpeckType.TYPE_4));
        assertEquals(Map.of(1, 4, 2, 1, 3, 2, 4, 1, 5, 1, 8, 1, 10, 1), analysis.sizeHistogram());
        assertEquals(OreSpeckAnalysis.Source.HOST_PALETTE, analysis.source());
    }

    @Test
    void keepsShapeCoordinatesAndOriginalColorsOfEachSpeck() {
        OreSpeckAnalysis analysis = SpeckTestTextures.exampleAnalysis();
        OreSpeck largest = analysis.specksOf(OreSpeckType.TYPE_4).get(0);

        assertEquals(4, largest.originX());
        assertEquals(8, largest.originY());
        assertEquals(4, largest.width());
        assertEquals(3, largest.height());
        assertArrayEquals(
                new boolean[] {
                    true, true, true, true,
                    true, true, true, true,
                    false, true, true, false
                },
                largest.shapeMask());
        for (int pixel = 0; pixel < largest.size(); pixel++) {
            int x = largest.originX() + largest.pixelX(pixel);
            int y = largest.originY() + largest.pixelY(pixel);
            int expected =
                    0xFF000000
                            | SpeckTestTextures.IRON_PALETTE[
                                    (x + y) % SpeckTestTextures.IRON_PALETTE.length];
            assertEquals(expected, largest.pixelColor(pixel));
        }
    }

    @Test
    void diagonallyTouchingPixelsFormOneSpeck() {
        ArgbImage host = SpeckTestTextures.host();
        String[] map = emptyMap();
        map[3] = "...x............";
        map[4] = "....x...........";
        map[5] = ".....x..........";
        OreSpeckAnalysis analysis =
                OreSpeckAnalysis.analyze(
                        SpeckTestTextures.ore(host, map, SpeckTestTextures.IRON_PALETTE), host);

        assertEquals(1, analysis.total());
        assertEquals(OreSpeckType.TYPE_2, analysis.specks().get(0).type());
    }

    @Test
    void greyOreIsNotConfusedWithGreyHostRock() {
        int[] silver = {0x9A9A9A, 0xC8C8C8, 0x5E5E5E};
        ArgbImage host = SpeckTestTextures.host();
        OreSpeckAnalysis analysis =
                OreSpeckAnalysis.analyze(
                        SpeckTestTextures.ore(host, SpeckTestTextures.EXAMPLE_MAP, silver), host);

        assertEquals(11, analysis.total());
    }

    @Test
    void opaqueTextureWithoutRockMatchesUsesProceduralOpening() {
        int[] pixels = new int[256];
        Arrays.fill(pixels, 0xFFBB8866);
        ArgbImage ore = new ArgbImage(16, 16, pixels);

        for (ArgbImage host : Arrays.asList(null, SpeckTestTextures.host())) {
            OreSpeckAnalysis analysis = OreSpeckAnalysis.analyze(ore, host);
            assertEquals(0, analysis.total());
            assertEquals(OreSpeckAnalysis.Source.PROCEDURAL, analysis.source());
            assertArrayEquals(pixels, analysis.proceduralTexture().pixels());
        }
    }

    @Test
    void aTextureContainingOnlyHostRockHasNoOreSurface() {
        ArgbImage host = SpeckTestTextures.host();
        OreSpeckAnalysis analysis = OreSpeckAnalysis.analyze(host, host);

        assertEquals(OreSpeckAnalysis.Source.NONE, analysis.source());
        assertNull(analysis.proceduralTexture());
    }

    @Test
    void incidentalRockColorDoesNotTurnAnOpaqueSurfaceIntoASpeck() {
        ArgbImage host = SpeckTestTextures.host();
        int[] pixels = new int[256];
        Arrays.fill(pixels, 0xFFBB8866);
        pixels[0] = host.get(0, 0);

        OreSpeckAnalysis analysis = OreSpeckAnalysis.analyze(new ArgbImage(16, 16, pixels), host);
        assertEquals(OreSpeckAnalysis.Source.PROCEDURAL, analysis.source());
        assertArrayEquals(pixels, analysis.proceduralTexture().pixels());
    }

    @Test
    void excludesRearrangedRockColorsAndKeepsNearButDistinctOreShades() {
        int[] hostPixels = new int[256];
        Arrays.fill(hostPixels, 0, 128, 0xFF808080);
        Arrays.fill(hostPixels, 128, 256, 0xFF909090);
        ArgbImage host = new ArgbImage(16, 16, hostPixels);

        int[] orePixels = new int[256];
        Arrays.fill(orePixels, 0, 128, 0xFF909090);
        Arrays.fill(orePixels, 128, 256, 0xFF808080);
        orePixels[100] = 0xFF818080;
        orePixels[101] = 0xFFBD9880;
        ArgbImage ore = new ArgbImage(16, 16, orePixels);

        assertSame(host, OreSpeckAnalysis.pickHost(ore, List.of(host)));
        OreSpeckAnalysis analysis = OreSpeckAnalysis.analyze(ore, host);

        assertEquals(1, analysis.total());
        assertEquals(2, analysis.totalPixels());
        assertEquals(0xFF818080, analysis.specks().getFirst().pixelColor(0));
        assertEquals(0xFFBD9880, analysis.specks().getFirst().pixelColor(1));
    }

    @Test
    void picksTheHostTextureTheOreWasPaintedOn() {
        ArgbImage stone = SpeckTestTextures.host();
        int[] otherPixels = new int[256];
        Arrays.fill(otherPixels, 0xFF3A2020);
        ArgbImage netherrack = new ArgbImage(16, 16, otherPixels);
        ArgbImage ore =
                SpeckTestTextures.ore(
                        stone, SpeckTestTextures.EXAMPLE_MAP, SpeckTestTextures.IRON_PALETTE);

        assertSame(stone, OreSpeckAnalysis.pickHost(ore, List.of(netherrack, stone)));
        assertNull(OreSpeckAnalysis.pickHost(ore, List.of(netherrack)));
    }

    @Test
    void recognizesAnAlignedRecoloredHostAndKeepsOnlyShadesAttachedToMineral() {
        int[] hostPixels = new int[256];
        int[] orePixels = new int[256];
        for (int index = 0; index < hostPixels.length; index++) {
            hostPixels[index] = (index & 1) == 0 ? 0xFF808080 : 0xFFA0A0A0;
            orePixels[index] = hostPixels[index] + 0x040404;
        }
        orePixels[51] = 0xFF50DDBD;
        orePixels[52] = 0xFF8A8080;
        orePixels[170] = 0xFF8A8080;
        ArgbImage host = new ArgbImage(16, 16, hostPixels);
        ArgbImage ore = new ArgbImage(16, 16, orePixels);

        assertSame(host, OreSpeckAnalysis.pickHost(ore, List.of(host)));
        OreSpeckAnalysis analysis = OreSpeckAnalysis.analyze(ore, host);
        assertEquals(1, analysis.total());
        assertEquals(2, analysis.totalPixels());
        assertEquals(0xFF8A8080, analysis.specks().getFirst().pixelColor(1));
    }

    @Test
    void splitsTwoMineralCoresJoinedByShadingWithoutLosingTheirOriginalPixels() {
        int[] hostPixels = new int[256];
        Arrays.fill(hostPixels, 0xFF808080);
        int[] orePixels = hostPixels.clone();
        for (int y = 6; y <= 8; y++) {
            Arrays.fill(orePixels, y * 16 + 2, y * 16 + 4, 0xFF4CDDC2);
            Arrays.fill(orePixels, y * 16 + 10, y * 16 + 12, 0xFF4CDDC2);
        }
        Arrays.fill(orePixels, 7 * 16 + 4, 7 * 16 + 10, 0xFF8A8080);

        OreSpeckAnalysis analysis =
                OreSpeckAnalysis.analyze(
                        new ArgbImage(16, 16, orePixels), new ArgbImage(16, 16, hostPixels));
        assertEquals(2, analysis.total());
        int[] reconstructed = hostPixels.clone();
        for (OreSpeck speck : analysis.specks()) {
            for (int pixel = 0; pixel < speck.size(); pixel++) {
                int x = speck.originX() + speck.pixelX(pixel);
                int y = speck.originY() + speck.pixelY(pixel);
                reconstructed[y * 16 + x] = speck.pixelColor(pixel);
            }
        }
        assertArrayEquals(orePixels, reconstructed);
    }

    @Test
    void higherResolutionTexturesAreReadOnTheSixteenPixelGrid() {
        ArgbImage host = SpeckTestTextures.host();
        ArgbImage ore =
                SpeckTestTextures.ore(
                        host, SpeckTestTextures.EXAMPLE_MAP, SpeckTestTextures.IRON_PALETTE);
        OreSpeckAnalysis analysis = OreSpeckAnalysis.analyze(upscale(ore), upscale(host));

        assertEquals(11, analysis.total());
    }

    @Test
    void availableHostPaletteStillFiltersTexturesWithTransparentPixels() {
        ArgbImage host = SpeckTestTextures.host();
        int[] pixels = host.pixels().clone();
        Arrays.fill(pixels, 0, 64, 0);
        pixels[80] = 0xFFBB8866;

        OreSpeckAnalysis analysis = OreSpeckAnalysis.analyze(new ArgbImage(16, 16, pixels), host);

        assertEquals(OreSpeckAnalysis.Source.HOST_PALETTE, analysis.source());
        assertEquals(1, analysis.totalPixels());
    }

    @Test
    void classifiesSizesIntoFourTypes() {
        assertEquals(OreSpeckType.TYPE_1, OreSpeckType.forSize(1));
        assertEquals(OreSpeckType.TYPE_1, OreSpeckType.forSize(2));
        assertEquals(OreSpeckType.TYPE_2, OreSpeckType.forSize(3));
        assertEquals(OreSpeckType.TYPE_2, OreSpeckType.forSize(4));
        assertEquals(OreSpeckType.TYPE_3, OreSpeckType.forSize(5));
        assertEquals(OreSpeckType.TYPE_3, OreSpeckType.forSize(8));
        assertEquals(OreSpeckType.TYPE_4, OreSpeckType.forSize(9));
        assertEquals(OreSpeckType.TYPE_4, OreSpeckType.forSize(40));
    }

    private static String[] emptyMap() {
        String[] map = new String[16];
        Arrays.fill(map, "................");
        return map;
    }

    private static ArgbImage upscale(ArgbImage image) {
        int[] pixels = new int[32 * 32];
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                pixels[y * 32 + x] = image.get(x / 2, y / 2);
            }
        }
        return new ArgbImage(32, 32, pixels);
    }
}
