package dev.client.ore.speck;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.world.level.levelgen.OreVisualStages;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class OreSpeckLayoutTest {
    private static final long SEED = 42L;

    @Test
    void normalStateReusesEveryOriginalSpeckOnceInsideTheInnerArea() {
        OreSpeckAnalysis analysis = SpeckTestTextures.exampleAnalysis();
        OreSpeckLayout layout = plan(analysis);
        List<OreSpeckLayout.Placement> normal = layout.placementsFor(1.0D);

        assertEquals(analysis.total(), layout.baseCount());
        assertEquals(analysis.total(), normal.size());
        for (OreSpeckType type : OreSpeckType.values()) {
            long placed =
                    normal.stream().filter(placement -> placement.speck().type() == type).count();
            assertEquals(analysis.count(type), placed, "type " + type.number());
        }
        assertTrue(
                analysis.specks()
                        .containsAll(
                                normal.stream().map(OreSpeckLayout.Placement::speck).toList()));
        for (OreSpeckLayout.Placement placement : normal) {
            assertFalse(placement.extra());
            assertTrue(placement.x() >= layout.innerMin() && placement.y() >= layout.innerMin());
            assertTrue(placement.x() + placement.speck().width() <= layout.innerMax());
            assertTrue(placement.y() + placement.speck().height() <= layout.innerMax());
        }
    }

    @Test
    void placesLargestTypesFirst() {
        List<OreSpeckLayout.Placement> normal =
                plan(SpeckTestTextures.exampleAnalysis()).normalPlacements();
        for (int index = 1; index < normal.size(); index++) {
            assertTrue(
                    normal.get(index - 1).speck().type().ordinal()
                            >= normal.get(index).speck().type().ordinal());
        }
    }

    @Test
    void normalSpecksStaySeparateSoTheirCountStaysVisible() {
        OreSpeckLayout layout = plan(SpeckTestTextures.exampleAnalysis());
        ArgbImage rendered = layout.renderOre(1.0D);
        boolean[] mask = new boolean[rendered.pixels().length];
        for (int index = 0; index < mask.length; index++) {
            mask[index] = ArgbImage.alpha(rendered.pixels()[index]) != 0;
        }

        assertEquals(layout.baseCount(), OreSpeckAnalysis.connectedSpecks(rendered, mask).size());
    }

    @Test
    void depletionRemovesWholeSpecksRelativeToTheOriginalCount() {
        OreSpeckAnalysis analysis = twelveSpecks();
        OreSpeckLayout layout = plan(analysis);

        assertFalse(layout.noiseMode());
        assertEquals(12, layout.placementsFor(1.0D).size());
        assertEquals(9, layout.placementsFor(0.75D).size());
        assertEquals(6, layout.placementsFor(0.5D).size());
        assertEquals(3, layout.placementsFor(0.25D).size());
        assertEquals(1, layout.placementsFor(0.08D).size());
        assertEquals(0, layout.placementsFor(0.0D).size());
    }

    @Test
    void typeOneSpecksAreOnlyAnAdditionOnTopOfVisibleOnes() {
        OreSpeckLayout layout = plan(twelveSpecks());
        for (double fill : new double[] {0.08D, 0.2D, 0.25D, 0.5D}) {
            List<OreSpeckLayout.Placement> kept = layout.placementsFor(fill);
            assertTrue(
                    kept.stream()
                            .noneMatch(
                                    placement -> placement.speck().type() == OreSpeckType.TYPE_1),
                    "fill " + fill);
        }
        assertTrue(
                layout.placementsFor(0.75D).stream()
                        .anyMatch(placement -> placement.speck().type() == OreSpeckType.TYPE_1));
    }

    @Test
    void textureOfOnlyTinySpecksStillShowsAtLeastThreePixels() {
        String[] map = new String[16];
        Arrays.fill(map, "................");
        map[2] = "..x....x....x...";
        map[6] = "..x....x....x...";
        map[10] = "..x....x....x...";
        ArgbImage host = SpeckTestTextures.host();
        OreSpeckLayout layout =
                plan(
                        OreSpeckAnalysis.analyze(
                                SpeckTestTextures.ore(host, map, SpeckTestTextures.IRON_PALETTE),
                                host));

        assertEquals(9, layout.baseCount());
        assertEquals(3, opaquePixels(layout.renderOre(0.08D)));
    }

    @Test
    void everyStateIsNestedInsideTheNextRicherOne() {
        for (OreSpeckAnalysis analysis :
                List.of(SpeckTestTextures.exampleAnalysis(), twelveSpecks(), singleLargeSpeck())) {
            OreSpeckLayout layout =
                    OreSpeckLayout.planVariant(
                            analysis, SEED, OreVisualStages.maximumFillFactor(), 0);
            int[] previous = null;
            for (int stage = 0; stage < OreVisualStages.COUNT; stage++) {
                ArgbImage rendered = layout.renderOreForStage(stage);
                assertEquals(
                        Math.round(OreVisualStages.fillFactor(stage) * analysis.totalPixels()),
                        opaquePixels(rendered));
                int[] current = rendered.pixels();
                if (previous != null) {
                    for (int index = 0; index < current.length; index++) {
                        if (previous[index] != 0) {
                            assertEquals(
                                    previous[index],
                                    current[index],
                                    "stage " + stage + " pixel " + index);
                        }
                    }
                }
                previous = current;
            }
        }
    }

    @Test
    void proceduralOpeningsStayStableAndRevealTheWholeTexture() {
        for (int size : new int[] {16, 32}) {
            int[] colors = new int[size * size];
            for (int index = 0; index < colors.length; index++) {
                colors[index] = 0xFFB26740 + index;
            }
            ArgbImage ore = new ArgbImage(size, size, colors);
            OreSpeckAnalysis analysis = OreSpeckAnalysis.analyze(ore, null, size);
            int[] coverage = new int[OreVisualStages.COUNT];
            java.util.Set<String> arrangements = new java.util.HashSet<>();
            for (int variant = 0; variant < 12; variant++) {
                OreSpeckLayout layout =
                        OreSpeckLayout.planVariant(analysis, SEED + variant, 1.6D, variant);
                ArgbImage previous = ArgbImage.blank(size, size);
                int[] synthesized = layout.renderOreForStage(OreVisualStages.COUNT - 1).pixels();
                java.util.Set<Integer> palette = new java.util.HashSet<>();
                for (int color : colors) {
                    palette.add(color);
                }
                for (int stage = 0; stage < OreVisualStages.COUNT; stage++) {
                    ArgbImage current = layout.renderOreForStage(stage);
                    int pixels = opaquePixels(current);
                    assertTrue(pixels > opaquePixels(previous));
                    if (variant == 0) {
                        coverage[stage] = pixels;
                    } else {
                        assertEquals(coverage[stage], pixels);
                    }
                    for (int index = 0; index < colors.length; index++) {
                        assertTrue(
                                current.pixels()[index] == 0
                                        || palette.contains(current.pixels()[index]));
                        assertTrue(
                                current.pixels()[index] == 0
                                        || current.pixels()[index] == synthesized[index]);
                        if (previous.pixels()[index] != 0) {
                            assertEquals(previous.pixels()[index], current.pixels()[index]);
                        }
                    }
                    assertEquals(0, opaquePixels(layout.renderTraceForStage(stage)));
                    previous = current;
                }
                assertArrayEquals(synthesized, previous.pixels());
                int[] middle = layout.renderOreForStage(OreVisualStages.NORMAL_STAGE).pixels();
                assertArrayEquals(
                        middle,
                        OreSpeckLayout.planVariant(analysis, SEED + variant, 1.6D, variant)
                                .renderOreForStage(OreVisualStages.NORMAL_STAGE)
                                .pixels());
                arrangements.add(Arrays.toString(middle));
            }
            assertEquals(12, arrangements.size());
        }
    }

    @Test
    void solidOreBreaksTheHostBorderEvenAtTheLowestStage() {
        for (int size : new int[] {16, 32}) {
            int[] colors = new int[size * size];
            for (int i = 0; i < colors.length; i++) colors[i] = 0xFF604020 + i % 16;
            OreSpeckAnalysis analysis =
                    OreSpeckAnalysis.solidSurface(new ArgbImage(size, size, colors), size);
            for (int variant = 0; variant < 12; variant++) {
                for (int seed = 0; seed < 8; seed++) {
                    OreSpeckLayout layout =
                            OreSpeckLayout.planVariant(analysis, SEED + seed, 1.6D, variant);
                    int[] first = layout.renderOreForStage(0).pixels();
                    int contacts = 0;
                    for (int i = 1; i < size - 1; i++) {
                        if (first[i] != 0) contacts |= 1;
                        if (first[(size - 1) * size + i] != 0) contacts |= 2;
                        if (first[i * size] != 0) contacts |= 4;
                        if (first[i * size + size - 1] != 0) contacts |= 8;
                    }
                    assertTrue(contacts != 0, "variant " + variant + ", seed " + seed);
                }
            }
        }
    }

    @Test
    void overfillAddsMostlySmallExtrasThatMayUseTheWholeTexture() {
        OreSpeckAnalysis analysis = SpeckTestTextures.exampleAnalysis();
        OreSpeckLayout layout = plan(analysis);
        double maximum = OreVisualStages.maximumFillFactor();
        List<OreSpeckLayout.Placement> overfilled = layout.placementsFor(maximum);

        assertTrue(layout.placementsFor(1.3D).size() > analysis.total());
        assertTrue(overfilled.size() > layout.placementsFor(1.3D).size());
        List<OreSpeckLayout.Placement> extras =
                overfilled.stream().filter(OreSpeckLayout.Placement::extra).toList();
        long small =
                extras.stream()
                        .filter(
                                placement ->
                                        placement.speck().type().ordinal()
                                                <= OreSpeckType.TYPE_2.ordinal())
                        .count();
        assertTrue(small * 2 > extras.size(), "extras should be mostly type 1-2");
        for (OreSpeckLayout.Placement placement : extras) {
            assertTrue(
                    placement.x() >= 0
                            && placement.x() + placement.speck().width() <= layout.size());
            assertTrue(
                    placement.y() >= 0
                            && placement.y() + placement.speck().height() <= layout.size());
        }
    }

    @Test
    void earlyExtrasAreNeverLargerThanTypeTwo() {
        OreSpeckLayout layout = plan(twelveSpecks());
        List<OreSpeckLayout.Placement> extras =
                layout.placementsFor(1.5D).stream()
                        .filter(OreSpeckLayout.Placement::extra)
                        .toList();

        assertEquals(6, extras.size());
        assertTrue(
                extras.stream()
                        .allMatch(
                                placement ->
                                        placement.speck().type().ordinal()
                                                <= OreSpeckType.TYPE_2.ordinal()));
    }

    @Test
    void fewOrDominantSpecksFallBackToNoiseClipping() {
        OreSpeckLayout layout = plan(singleLargeSpeck());
        int full = opaquePixels(layout.renderOre(1.0D));
        int half = opaquePixels(layout.renderOre(0.5D));

        assertTrue(layout.noiseMode());
        assertEquals(1, layout.placementsFor(0.5D).size());
        assertEquals(Math.round(full * 0.5D), half);
        assertTrue(opaquePixels(layout.renderOre(0.08D)) >= OreSpeckType.TYPE_2.minimumSize());
    }

    @Test
    void touchingBlocksInOneWallGetDifferentArrangements() {
        int face = 3;
        int[][] planes = {{1, 0, 0, 0, 1, 0}, {1, 0, 0, 0, 0, 1}, {0, 1, 0, 0, 0, 1}};
        for (int[] plane : planes) {
            for (int a = -20; a < 20; a++) {
                for (int b = -20; b < 20; b++) {
                    int x = plane[0] * a + plane[3] * b;
                    int y = plane[1] * a + plane[4] * b;
                    int z = plane[2] * a + plane[5] * b;
                    if (Math.floorMod(x, 8) == 7
                            || Math.floorMod(y, 8) == 7
                            || Math.floorMod(z, 8) == 7) {
                        continue;
                    }
                    int variant = OreSpeckLayout.variantFor(x, y, z, face, 8);
                    for (int[] step : new int[][] {{1, 0}, {0, 1}, {1, 1}, {1, -1}}) {
                        int nx = x + plane[0] * step[0] + plane[3] * step[1];
                        int ny = y + plane[1] * step[0] + plane[4] * step[1];
                        int nz = z + plane[2] * step[0] + plane[5] * step[1];
                        if (Math.floorDiv(nx, 8) != Math.floorDiv(x, 8)
                                || Math.floorDiv(ny, 8) != Math.floorDiv(y, 8)
                                || Math.floorDiv(nz, 8) != Math.floorDiv(z, 8)) {
                            continue;
                        }
                        assertTrue(
                                variant != OreSpeckLayout.variantFor(nx, ny, nz, face, 8),
                                x + "," + y + "," + z);
                    }
                }
            }
        }
    }

    @Test
    void fiveBlocksInARowAllLookDifferent() {
        java.util.Set<Integer> variants = new java.util.HashSet<>();
        for (int x = 0; x < 5; x++) {
            variants.add(OreSpeckLayout.variantFor(x, 12, -40, 2, 8));
        }
        assertEquals(5, variants.size());
    }

    @Test
    void traceHasTheOrePixelsWithoutAnyColor() {
        OreSpeckLayout layout = plan(SpeckTestTextures.exampleAnalysis());
        int[] ore = layout.renderOre(1.0D).pixels();
        int[] trace = layout.renderTrace(1.0D).pixels();
        for (int index = 0; index < ore.length; index++) {
            assertEquals(ArgbImage.alpha(ore[index]), ArgbImage.alpha(trace[index]));
            assertEquals(ArgbImage.red(trace[index]), ArgbImage.green(trace[index]));
            assertEquals(ArgbImage.green(trace[index]), ArgbImage.blue(trace[index]));
        }
    }

    @Test
    void differentSeedsArrangeTheSameSpecksDifferently() {
        OreSpeckAnalysis analysis = SpeckTestTextures.exampleAnalysis();
        double maximum = OreVisualStages.maximumFillFactor();
        java.util.Set<String> arrangements = new java.util.HashSet<>();
        for (long seed = 0; seed < 8; seed++) {
            OreSpeckLayout layout = OreSpeckLayout.plan(analysis, seed, maximum);
            assertEquals(analysis.total(), layout.placementsFor(1.0D).size());
            arrangements.add(Arrays.toString(layout.renderOre(1.0D).pixels()));
        }
        assertEquals(8, arrangements.size());
    }

    @Test
    void variantsChangeShapesWhilePreservingCoverageAndPalette() {
        OreSpeckAnalysis analysis = SpeckTestTextures.exampleAnalysis();
        double maximum = OreVisualStages.maximumFillFactor();
        var scattered = OreSpeckLayout.planVariant(analysis, SEED, maximum, 0);
        var fragmented = OreSpeckLayout.planVariant(analysis, SEED, maximum, 3);

        assertTrue(fragmented.normalPlacements().size() > scattered.normalPlacements().size());

        int[] source = scattered.renderOre(1.0D).pixels().clone();
        Arrays.sort(source);
        for (int variant = 0; variant < 12; variant++) {
            var layout = OreSpeckLayout.planVariant(analysis, SEED, maximum, variant);
            int[] normal = layout.renderOre(1.0D).pixels();
            int[] depleted = layout.renderOre(0.55D).pixels();
            int[] sorted = normal.clone();
            Arrays.sort(sorted);
            assertArrayEquals(source, sorted);
            assertEquals(
                    Math.round(analysis.totalPixels() * 0.55D),
                    opaquePixels(layout.renderOre(0.55D)));
            assertEquals(
                    Math.round(analysis.totalPixels() * maximum),
                    opaquePixels(layout.renderOre(maximum)));
            assertArrayEquals(
                    normal,
                    OreSpeckLayout.planVariant(analysis, SEED, maximum, variant)
                            .renderOre(1.0D)
                            .pixels());
            for (int index = 0; index < normal.length; index++) {
                int color = normal[index];
                assertTrue(depleted[index] == 0 || depleted[index] == color);
            }
        }
    }

    @Test
    void depletionRemainsVisibleOnBothHalvesOfAPatternedFace() {
        OreSpeckAnalysis analysis = SpeckTestTextures.exampleAnalysis();
        double maximum = OreVisualStages.maximumFillFactor();
        for (int variant = 0; variant < 12; variant++) {
            OreSpeckLayout layout = OreSpeckLayout.planVariant(analysis, SEED, maximum, variant);
            for (double fill : new double[] {0.2D, 0.55D, 1.0D, maximum}) {
                ArgbImage image = layout.renderOre(fill);
                int left = 0;
                int top = 0;
                int total = opaquePixels(image);
                for (int y = 0; y < image.height(); y++) {
                    for (int x = 0; x < image.width(); x++) {
                        if (image.get(x, y) != 0) {
                            left += x < image.width() / 2 ? 1 : 0;
                            top += y < image.height() / 2 ? 1 : 0;
                        }
                    }
                }
                int minimum = Math.max(1, total / 8);
                String context = "variant " + variant + ", fill " + fill;
                assertTrue(Math.min(left, total - left) >= minimum, "left/right: " + context);
                assertTrue(Math.min(top, total - top) >= minimum, "top/bottom: " + context);
            }
        }
    }

    @Test
    void nearlyEmptyFaceRetainsSmallConnectedSpecks() {
        OreSpeckAnalysis analysis = SpeckTestTextures.exampleAnalysis();
        double maximum = OreVisualStages.maximumFillFactor();
        for (int variant = 0; variant < 12; variant++) {
            OreSpeckLayout layout = OreSpeckLayout.planVariant(analysis, SEED, maximum, variant);
            ArgbImage sparse = layout.renderOreForStage(0);
            ArgbImage depleted = layout.renderOreForStage(1);
            boolean[] mask = new boolean[sparse.pixels().length];
            for (int pixel = 0; pixel < mask.length; pixel++) {
                if (sparse.pixels()[pixel] != 0) {
                    mask[pixel] = true;
                    assertEquals(depleted.pixels()[pixel], sparse.pixels()[pixel]);
                }
            }
            assertEquals(Math.round(analysis.totalPixels() * 0.2D), opaquePixels(sparse));
            int isolated =
                    OreSpeckAnalysis.connectedSpecks(sparse, mask).stream()
                            .filter(speck -> speck.size() == 1)
                            .mapToInt(OreSpeck::size)
                            .sum();
            assertTrue(isolated <= 1, "variant " + variant);
        }
    }

    @Test
    void sameSeedGivesTheSameLayout() {
        OreSpeckAnalysis analysis = SpeckTestTextures.exampleAnalysis();
        for (int stage = 0; stage < OreVisualStages.COUNT; stage++) {
            double fill = OreVisualStages.fillFactor(stage);
            assertArrayEquals(
                    plan(analysis).renderOre(fill).pixels(),
                    plan(analysis).renderOre(fill).pixels());
        }
    }

    @Test
    void smallTemplatesAreCutFromLargerSpecksWhenTheOriginalHasNone() {
        OreSpeckAnalysis analysis = singleLargeSpeck();
        Random random = new Random(SEED);
        for (int attempt = 0; attempt < 20; attempt++) {
            OreSpeck small = OreSpeckLayout.templateOfType(analysis, OreSpeckType.TYPE_1, random);
            assertEquals(OreSpeckType.TYPE_1, small.type());
            boolean[] mask = small.shapeMask();
            ArgbImage image =
                    new ArgbImage(
                            small.width(), small.height(), new int[small.width() * small.height()]);
            assertEquals(1, OreSpeckAnalysis.connectedSpecks(image, mask).size());
        }
    }

    @Test
    void emptyAnalysisRendersNothing() {
        OreSpeckLayout layout = plan(OreSpeckAnalysis.empty());
        assertEquals(0, opaquePixels(layout.renderOre(OreVisualStages.maximumFillFactor())));
    }

    private static OreSpeckLayout plan(OreSpeckAnalysis analysis) {
        return OreSpeckLayout.plan(analysis, SEED, OreVisualStages.maximumFillFactor());
    }

    private static int opaquePixels(ArgbImage image) {
        return (int)
                Arrays.stream(image.pixels()).filter(color -> ArgbImage.alpha(color) != 0).count();
    }

    /** Twelve specks: 6 of type 1, 4 of type 2, 2 of type 3. */
    private static OreSpeckAnalysis twelveSpecks() {
        String[] map = {
            "a...a...a...a...",
            "................",
            "a...a...........",
            "................",
            "bb...bb...bb....",
            "b.....b....b....",
            "................",
            "bb..............",
            "bb..............",
            "................",
            "ccc....ccc......",
            "cc......ccc.....",
            "................",
            "................",
            "................",
            "................"
        };
        ArgbImage host = SpeckTestTextures.host();
        OreSpeckAnalysis analysis =
                OreSpeckAnalysis.analyze(
                        SpeckTestTextures.ore(host, map, SpeckTestTextures.IRON_PALETTE), host);
        assertEquals(12, analysis.total());
        assertEquals(6, analysis.count(OreSpeckType.TYPE_1));
        assertEquals(4, analysis.count(OreSpeckType.TYPE_2));
        assertEquals(2, analysis.count(OreSpeckType.TYPE_3));
        return analysis;
    }

    private static OreSpeckAnalysis singleLargeSpeck() {
        String[] map = new String[16];
        Arrays.fill(map, "................");
        map[5] = "....xxxxx.......";
        map[6] = "...xxxxxxx......";
        map[7] = "....xxxxx.......";
        ArgbImage host = SpeckTestTextures.host();
        return OreSpeckAnalysis.analyze(
                SpeckTestTextures.ore(host, map, SpeckTestTextures.IRON_PALETTE), host);
    }
}
