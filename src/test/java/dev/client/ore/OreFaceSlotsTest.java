package dev.client.ore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.client.ore.speck.ArgbImage;
import dev.client.ore.speck.OreSpeckAnalysis;
import dev.client.ore.speck.OreSpeckLayout;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OreFaceSlotsTest {
    @Test
    void tilePhaseUsesTheSameProjectedAxesAsTheSixOverlayQuads() {
        for (var face : net.minecraft.core.Direction.values()) {
            int faceSalt = face.ordinal();
            int[][] step =
                    switch (face) {
                        case DOWN -> new int[][] {{1, 0, 0}, {0, 0, -1}};
                        case UP -> new int[][] {{1, 0, 0}, {0, 0, 1}};
                        case NORTH -> new int[][] {{-1, 0, 0}, {0, -1, 0}};
                        case SOUTH -> new int[][] {{1, 0, 0}, {0, -1, 0}};
                        case WEST -> new int[][] {{0, 0, 1}, {0, -1, 0}};
                        case EAST -> new int[][] {{0, 0, -1}, {0, -1, 0}};
                    };
            var slots = OreFaceSlots.uniform(true).withConnectedGroups(1);
            for (int x = -17; x <= 17; x++) {
                int y = -x - 3;
                int z = x + 7;
                int tile = OreFaceSlots.connectedVariant(x, y, z, face);
                int[] u = step[0], v = step[1];
                assertEquals(
                        tile / 4 * 4 + (tile + 1) % 4,
                        OreFaceSlots.connectedVariant(x + u[0], y + u[1], z + u[2], face));
                assertEquals(
                        (tile + 4) % 12,
                        OreFaceSlots.connectedVariant(x + v[0], y + v[1], z + v[2], face));
                assertEquals(tile, slots.connectedVariantKey(x, y, z, face));
                assertEquals(
                        tile, slots.connectedVariantKey(x, y, z, null) >>> (4 * faceSalt) & 15);
            }
        }
    }

    @Test
    void oneExtractedFaceSuppliesEverySideOfTheBlock() {
        ArgbImage stone = solidImage(0xFF808080);
        ArgbImage ore = solidImage(0xFF808080);
        ore.pixels()[8 * 16 + 7] = 0xFF4CDDC2;
        OreSpeckAnalysis solid = OreSpeckAnalysis.analyze(solidImage(0xFF4CDDC2), stone);
        OreSpeckAnalysis bare = OreSpeckAnalysis.analyze(stone, stone);
        OreSpeckAnalysis specks = OreSpeckAnalysis.analyze(ore, stone);
        assertEquals(OreSpeckAnalysis.Source.PROCEDURAL, solid.source());
        assertEquals(OreSpeckAnalysis.Source.NONE, bare.source());
        assertEquals(OreSpeckAnalysis.Source.HOST_PALETTE, specks.source());

        OreFaceSlots.FaceAnalyses selected =
                OreFaceSlots.resolve(List.of(0, 0, 1, 2, 0, 1), List.of(solid, bare, specks));
        assertEquals(List.of(specks), selected.groups());
        for (int face = 0; face < 6; face++) {
            assertFalse(selected.slots().procedural(face));
            assertEquals(5, selected.slots().variant(face, 5, OreFaceSlots.variantCount(16)));
        }
    }

    @Test
    void bareStoneAndUnseparableFacesKeepTheirOriginalFallbacks() {
        ArgbImage stone = solidImage(0xFF808080);
        OreSpeckAnalysis solid = OreSpeckAnalysis.analyze(solidImage(0xFF4CDDC2), stone);
        OreSpeckAnalysis bare = OreSpeckAnalysis.analyze(stone, stone);
        List<OreSpeckAnalysis> analyses = List.of(solid, bare);

        OreFaceSlots.FaceAnalyses selected =
                OreFaceSlots.resolve(List.of(0, 1, 0, 1, 0, 1), analyses);
        assertEquals(analyses, selected.groups());
        assertTrue(selected.slots().procedural(0));
        assertFalse(selected.slots().procedural(1));
    }

    @Test
    void visualVariantsReuseAtlasSlotsDeterministically() {
        for (int resolution : List.of(16, 32)) {
            int layouts = OreFaceSlots.variantCount(resolution);
            int visualVariants = layouts * 2;
            Set<Integer> choices = new HashSet<>();
            for (int x = 0; x < 128; x++) {
                int choice = OreSpeckLayout.variantFor(x, 12, -40, 2, visualVariants);
                assertEquals(choice, OreSpeckLayout.variantFor(x, 12, -40, 2, visualVariants));
                choices.add(choice);
                int slot = choice % layouts;
                assertTrue(slot >= 0 && slot < layouts);
            }
            assertEquals(visualVariants, choices.size());
        }
    }

    @Test
    void aUniformMaterialKeepsAllPositionVariants() {
        int layouts = OreFaceSlots.variantCount(16);
        for (int face = 0; face < 6; face++) {
            for (int variant = 0; variant < layouts; variant++) {
                assertEquals(variant, OreFaceSlots.UNIFORM.variant(face, variant, layouts));
            }
        }
    }

    @Test
    void eachDistinctFaceKeepsItsOwnVariantsInTheExistingAtlas() {
        int layouts = OreFaceSlots.variantCount(16);
        OreFaceSlots slots =
                new OreFaceSlots(
                        List.of(0, 1, 2, 3, 4, 5), List.of(true, false, false, false, false, true));
        Set<Integer> allVariants = new HashSet<>();
        for (int face = 0; face < 6; face++) {
            Set<Integer> variants = new HashSet<>();
            for (int variant = 0; variant < layouts; variant++) {
                variants.add(slots.variant(face, variant, layouts));
            }
            assertEquals(2, variants.size());
            assertTrue(Collections.disjoint(variants, allVariants));
            allVariants.addAll(variants);
        }
        assertEquals(layouts, allVariants.size());
        assertTrue(slots.procedural(0));
        assertFalse(slots.procedural(1));
    }

    @Test
    void solidLayoutsDoNotRepeatAlongTheOldLatticeDirection() {
        for (int resolution : List.of(16, 32)) {
            int layouts = OreFaceSlots.variantCount(resolution);
            OreFaceSlots slots = new OreFaceSlots(List.of(0, 0, 1, 1, 1, 1), List.of(true, true));
            int repeated = 0;
            int samples = 0;
            Set<Integer> choices = new HashSet<>();
            for (int x = -24; x < 24; x++) {
                for (int z = -24; z < 24; z++) {
                    int a = slots.positionVariant(x, -35, z, 2, layouts);
                    int b = slots.positionVariant(x - 2, -35, z + 1, 2, layouts);
                    choices.add(a);
                    // Count true sprite matches, not just differences in mirroring.
                    if (slots.variant(1, a % layouts, layouts)
                            == slots.variant(1, b % layouts, layouts)) {
                        repeated++;
                    }
                    samples++;
                    assertEquals(a, slots.positionVariant(x, -35, z, 2, layouts));
                }
            }
            assertEquals(OreFaceSlots.SOLID_VARIANTS, choices.size());
            assertTrue(repeated < samples / 2, "visible diagonal repetition: " + repeated);
        }
    }

    @Test
    void topAndSideGetTwelveIndependentLayoutsAtBothResolutions() {
        for (int resolution : List.of(16, 32)) {
            int bank = OreFaceSlots.variantCount(resolution);
            var slots =
                    new OreFaceSlots(List.of(0, 0, 1, 1, 1, 1), List.of(true, true))
                            .withSpill(bank, 5, OreFaceSlots.SPILL_CAPACITY - 5);
            assertEquals(24, slots.layoutCount(bank));
            assertEquals(resolution == 16 ? 0 : 8, slots.spillCount());
            var top = new HashSet<Integer>();
            var side = new HashSet<Integer>();
            for (int v = 0; v < 12; v++) {
                top.add(slots.variant(0, v, slots.layoutCount(bank)));
                side.add(slots.variant(2, v, slots.layoutCount(bank)));
            }
            assertEquals(12, top.size());
            assertEquals(12, side.size());
            assertTrue(Collections.disjoint(top, side));
        }
    }

    @Test
    void exhaustedSpillNeverAliasesAnotherFaceOrChangesOrdinaryOre() {
        var block = new OreFaceSlots(List.of(0, 1, 2, 3, 4, 5), Collections.nCopies(6, true));
        var limited = block.withSpill(8, 255, 1);
        assertEquals(1, limited.spillCount());
        assertEquals(17, limited.layoutCount(8));
        for (int face = 0; face < 6; face++) {
            for (int variant = 0; variant < 12; variant++) {
                int slot = limited.variant(face, variant, limited.layoutCount(8));
                assertTrue(slot < 17);
                assertEquals(face, slot % 6);
            }
        }
        assertEquals(OreFaceSlots.UNIFORM, OreFaceSlots.UNIFORM.withSpill(8, 0, 256));
    }

    @Test
    void ordinarySpecksKeepTheirExistingPositionVariants() {
        for (int x = -16; x < 16; x++) {
            assertEquals(
                    OreSpeckLayout.variantFor(x, 12, -40, 2, 24),
                    OreFaceSlots.UNIFORM.positionVariant(x, 12, -40, 2, 12));
        }
    }

    private static ArgbImage solidImage(int argb) {
        int[] pixels = new int[16 * 16];
        Arrays.fill(pixels, argb);
        return new ArgbImage(16, 16, pixels);
    }
}
