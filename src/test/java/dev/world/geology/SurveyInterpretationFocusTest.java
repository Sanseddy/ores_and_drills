package dev.world.geology;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.world.geology.ore.OreIdentification;
import dev.world.geology.ore.OreSignature;
import dev.world.geology.ore.OreTraits;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class SurveyInterpretationFocusTest {
    private static final String DIAMOND = "minecraft:deepslate_diamond_ore";

    @Test
    void keepsDiamondLeadThatDoesNotMakeTheOrdinaryShortlist() {
        OreIdentification.Candidate diamond = diamond(0.008D, 0.003D);
        var common =
                new OreIdentification.Candidate(OreIdentification.Source.CAVITY, null, null, 0.10D);
        var entries = new ArrayList<>(Collections.nCopies(6, common));
        entries.add(diamond);
        var result = new OreIdentification.Result(entries, 0.40D);
        assertNull(SurveyInterpretation.focusCandidate(result.top(5, 0.02D), DIAMOND));
        assertSame(diamond, SurveyInterpretation.focusCandidate(result, DIAMOND));
    }

    @Test
    void rejectsNoiseBackgroundAndOtherOres() {
        assertNull(
                SurveyInterpretation.focusCandidate(
                        result(diamond(0.008D, 0.02D), 0.40D), DIAMOND));
        assertNull(
                SurveyInterpretation.focusCandidate(
                        result(diamond(0.025D, 0.003D), 0.15D), DIAMOND));
        assertNull(
                SurveyInterpretation.focusCandidate(
                        result(diamond(0.20D, 0.003D), 0.80D), "minecraft:emerald_ore"));
    }

    @Test
    void keepsVeryRareLeadOnlyIfTheMeasuredSignatureFits() {
        var rare = diamond(0.0006D, 0.0001D);
        var other = otherOre(0.50D, 0.70D);
        assertSame(
                rare,
                SurveyInterpretation.focusCandidate(
                        new OreIdentification.Result(List.of(other, rare), 0.70D), DIAMOND));

        var background = diamond(0.00008D, 0.0001D);
        assertNull(
                SurveyInterpretation.focusCandidate(
                        new OreIdentification.Result(List.of(other, background), 0.70D), DIAMOND));

        var strongerFit = otherOre(0.02D, 0.001D);
        assertNull(
                SurveyInterpretation.focusCandidate(
                        new OreIdentification.Result(List.of(other, strongerFit, rare), 0.70D),
                        DIAMOND));
        assertNull(SurveyInterpretation.focusCandidate(result(rare, 0.10D), DIAMOND));
    }

    @Test
    void regionalReportKeepsMoreThanFiveOresButDoesNotTurnNoiseIntoCandidates() {
        var entries = new ArrayList<OreIdentification.Candidate>();
        for (int i = 0; i < 10; i++) {
            var traits =
                    new OreTraits(
                            "material_" + i,
                            "mod:ore_" + i,
                            OreTraits.Category.METALLIC,
                            2,
                            4.5,
                            -64,
                            16,
                            0.5D);
            entries.add(
                    new OreIdentification.Candidate(
                            OreIdentification.Source.ORE,
                            new OreSignature(
                                    traits, new RockProperties(3.0D, 5000.0D, 100.0D), 0.09D),
                            traits.category(),
                            0.08D));
        }
        var compatibleRare = diamond(0.003D, 0.001D);
        var incompatibleOre = otherOre(0.0003D, 0.10D);
        entries.add(compatibleRare);
        entries.add(incompatibleOre);
        var regional =
                SurveyInterpretation.regionalCandidates(
                        new OreIdentification.Result(entries, 0.8033D));
        assertEquals(11, regional.size());
        assertTrue(regional.contains(compatibleRare));
        assertFalse(regional.contains(incompatibleOre));
        assertFalse(
                SurveyInterpretation.regionalCandidates(
                                new OreIdentification.Result(List.of(compatibleRare), 0.15D))
                        .contains(compatibleRare));
    }

    private static OreIdentification.Candidate otherOre(double probability, double prevalence) {
        var traits =
                new OreTraits(
                        "emerald",
                        "minecraft:emerald_ore",
                        OreTraits.Category.GEM,
                        2,
                        4.5,
                        0,
                        64,
                        32);
        var signature =
                new OreSignature(traits, new RockProperties(3.0D, 5000.0D, 100.0D), prevalence);
        return new OreIdentification.Candidate(
                OreIdentification.Source.ORE, signature, traits.category(), probability);
    }

    private static OreIdentification.Result result(
            OreIdentification.Candidate candidate, double ore) {
        return new OreIdentification.Result(List.of(candidate), ore);
    }

    private static OreIdentification.Candidate diamond(double probability, double prevalence) {
        var traits =
                new OreTraits("diamond", DIAMOND, OreTraits.Category.GEM, 2, 4.5, -64, 16, 0.5);
        // Filtering only uses identity and prevalence. Do not initialize Minecraft registries.
        var mineral = new RockProperties(3.5D, 6000.0D, 120.0D);
        var signature = new OreSignature(traits, mineral, prevalence);
        return new OreIdentification.Candidate(
                OreIdentification.Source.ORE, signature, traits.category(), probability);
    }
}
