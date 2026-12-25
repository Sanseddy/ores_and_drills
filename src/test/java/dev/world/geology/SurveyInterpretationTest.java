package dev.world.geology;

import static dev.world.geology.SurveyFixtures.input;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.world.geology.lidar.LidarExtraction;
import dev.world.geology.lidar.LidarMap;
import dev.world.geology.lidar.LidarSample;
import dev.world.geology.ore.OreIdentification;
import dev.world.geology.ore.OreSignature;
import dev.world.geology.ore.VanillaOres;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SurveyInterpretationTest {
    private static final long DEPOSIT = 5L;

    private static final OreSignature IRON = VanillaOres.signature("iron");

    private static List<SurveyTarget> interpret(int level) {
        SurveyInput input = survey(level);
        SeismicForwardModel.Output output = SeismicForwardModel.run(input, () -> false);
        assertNotNull(output);
        return interpret(input, output);
    }

    private static List<SurveyTarget> interpret(
            SurveyInput input, SeismicForwardModel.Output output) {
        return SurveyInterpretation.interpret(input, output, Set.of(DEPOSIT), VanillaOres.table());
    }

    private static SurveyInput survey(int level) {
        List<SubsurfaceBody> bodies =
                DepositBodies.bodies(
                        DEPOSIT,
                        3,
                        40,
                        10,
                        -30,
                        25,
                        18,
                        6,
                        IRON.mineral(),
                        NaturalGeology.host(SurveyFixtures.SETTING, 10),
                        1.0D);
        return input(
                SurveyMode.DETAILED, 512, new double[0], new double[0], bodies, null, 777L, level);
    }

    private static SurveyTarget deposit(List<SurveyTarget> targets) {
        for (SurveyTarget target : targets) {
            if (target.key() == DEPOSIT) {
                return target;
            }
        }
        throw new AssertionError("deposit not among the targets");
    }

    @Test
    void lowLevelsNameOnlyOreClasses() {
        SurveyTarget target = deposit(interpret(0));
        assertEquals(SurveyTarget.Detail.FOOTPRINT, target.detail());
        assertFalse(target.candidates().isEmpty());
        for (SurveyTarget.Candidate candidate : target.candidates()) {
            assertTrue(candidate.oreId().isEmpty(), "level 0 named an ore");
        }
        assertTrue(target.depthKnown());
        assertTrue(Double.isNaN(target.thickness()));
    }

    @Test
    void upgradesRevealNamesOutlinesAndTheLens() {
        SurveyTarget named = deposit(interpret(1));
        assertTrue(named.candidates().stream().anyMatch(candidate -> !candidate.oreId().isEmpty()));
        SurveyTarget outline = deposit(interpret(2));
        assertEquals(SurveyTarget.Detail.OUTLINE, outline.detail());
        SurveyTarget lens = deposit(interpret(3));
        assertEquals(SurveyTarget.Detail.CORE, lens.detail());
        assertTrue(Double.isFinite(lens.thickness()));
        // The lens is reported near the deposit, within its stated uncertainty.
        double offset = Math.hypot(lens.x() - 40, lens.z() + 30);
        assertTrue(offset <= lens.positionError() * 4.0D + 8.0D, "lens misplaced by " + offset);
        assertTrue(Math.abs(lens.y() - 10) <= lens.depthError() * 4.0D + 8.0D);
        // Never the exact block position: the survey's own error is in every estimate.
        assertTrue(lens.positionError() > 0.0D);
    }

    @Test
    void theTrueOreLeadsOnceTheScannerIsFullyUpgraded() {
        SurveyTarget target = deposit(interpret(ScannerUpgrade.MAX_LEVEL));
        SurveyTarget.Candidate best = target.candidates().getFirst();
        assertEquals(OreIdentification.Source.ORE, best.source());
        assertEquals(IRON.oreId(), best.oreId());
        assertTrue(target.oreProbability() > 0.5D);
    }

    @Test
    void theDepositsMapPointsBelongToItsTargetAtEveryLevel() {
        for (int level = 0; level <= ScannerUpgrade.MAX_LEVEL; level++) {
            SurveyInput input = survey(level);
            SeismicForwardModel.Output output = SeismicForwardModel.run(input, () -> false);
            assertNotNull(output);
            List<SurveyTarget> targets = interpret(input, output);
            int object = targets.indexOf(deposit(targets)) + 1;
            int near = 0;
            int attached = 0;
            for (LidarMap.Keyed keyed : LidarExtraction.anomalies(input, output, targets)) {
                LidarSample sample = keyed.sample();
                if (Math.hypot(sample.x() - 40, sample.z() + 30) <= 100.0D) {
                    near++;
                    attached += sample.object() == object ? 1 : 0;
                }
            }
            // From level 3 the target is the lens, far smaller than the halo that makes most of
            // the anomaly; the halo's points must still belong to it rather than to nothing.
            assertTrue(near > 0, "level " + level + " shows no points at the deposit");
            assertTrue(
                    attached >= near * 0.9D,
                    "level " + level + ": " + attached + " of " + near + " points attached");
        }
    }

    @Test
    void focusedScanCanReportAVeryRareButMeasuredMineralAtItsUnchangedProbability() {
        SurveyInput input = survey(ScannerUpgrade.MAX_LEVEL);
        SeismicForwardModel.Output output = SeismicForwardModel.run(input, () -> false);
        assertNotNull(output);
        // Keep the physical deposit identical but make that mineral extremely rare; only the
        // prior changes. The station must not confuse low prevalence with poor signal fit.
        List<OreSignature> rareTable =
                VanillaOres.table().stream()
                        .map(
                                ore ->
                                        ore.oreId().equals(IRON.oreId())
                                                ? new OreSignature(
                                                        ore.traits(), ore.mineral(), 0.00005D)
                                                : ore)
                        .toList();
        var deposits = Set.of(DEPOSIT);
        var focused =
                SurveyInterpretation.interpret(input, output, deposits, rareTable, IRON.oreId());
        var lead =
                deposit(focused).candidates().stream()
                        .filter(candidate -> candidate.oreId().equals(IRON.oreId()))
                        .findFirst()
                        .orElseThrow();
        assertTrue(lead.probability() > 0.0D && lead.probability() < 0.005D);
        int object = focused.indexOf(deposit(focused)) + 1;
        assertTrue(
                LidarExtraction.anomalies(input, output, focused, true).stream()
                        .anyMatch(point -> point.sample().object() == object));
    }

    @Test
    void coherentDeepEchoBecomesAWeakZoneInsteadOfBeingSilentlyDiscarded() {
        checkCoherentEcho(SurveyMode.DETAILED);
    }

    @Test
    void regionalSurveyFindsTheCoherentZoneBeneathAStrongerShallowEcho() {
        checkCoherentEcho(SurveyMode.REGIONAL);
    }

    private static void checkCoherentEcho(SurveyMode mode) {
        var diamond = VanillaOres.signature("diamond");
        var bodies =
                DepositBodies.bodies(
                        DEPOSIT,
                        2,
                        0,
                        -56,
                        0,
                        12.5D,
                        12.5D,
                        6,
                        diamond.mineral(),
                        NaturalGeology.host(SurveyFixtures.SETTING, -56),
                        1.0D);
        var input =
                new SurveyInput(
                        mode,
                        0,
                        64,
                        0,
                        mode == SurveyMode.REGIONAL ? 768 : 256,
                        -59,
                        SurveyFixtures.SETTING,
                        new double[0],
                        new double[0],
                        1,
                        false,
                        bodies,
                        List.of(),
                        null,
                        777L,
                        ScannerUpgrade.MAX_LEVEL);
        var deposits = Set.of(DEPOSIT);
        int resolution = input.resolution();
        int pixels = resolution * resolution;
        int bins = input.bins();
        int pixel = resolution / 2 * resolution + resolution / 2;
        int bin = bins - 2;
        int cell = pixel * bins + bin;
        float[] amplitude = new float[pixels];
        float[] sigma = new float[pixels];
        Arrays.fill(sigma, 1.0F);
        short[] depth = new short[pixels];
        float[] lateral = new float[pixels];
        Arrays.fill(lateral, (float) input.pixelSize());
        var map =
                new SurveyMap(
                        input.mode(),
                        input.centerX(),
                        input.centerZ(),
                        input.radius(),
                        resolution,
                        amplitude,
                        sigma,
                        depth,
                        new byte[pixels],
                        lateral,
                        null);
        int[] sources = new int[pixels];
        int[] depthSources = new int[pixels * bins];
        Arrays.fill(sources, SeismicForwardModel.SOURCE_NONE);
        Arrays.fill(depthSources, SeismicForwardModel.SOURCE_NONE);
        float[] volume = new float[pixels * bins];
        // Stronger shallow echo in the same column is not an ore.
        amplitude[pixel] = 5.3F;
        depth[pixel] = 62;
        sources[pixel] = SeismicForwardModel.SOURCE_CAVITY;
        volume[pixel * bins] = 5.3F;
        // A patch at a different depth, with the strengths observed in a dropped scan.
        depthSources[cell] = 0;
        volume[cell] = -3.0860F;
        volume[cell + bins] = -3.0844F;
        volume[cell + resolution * bins] = -3.0814F;
        volume[cell + (resolution + 1) * bins] = -3.0804F;
        var output = new SeismicForwardModel.Output(map, sources, volume, bins, depthSources);
        var target =
                deposit(
                        SurveyInterpretation.interpret(
                                input, output, deposits, VanillaOres.table()));
        assertEquals(SurveyTarget.Detail.FOOTPRINT, target.detail());
        assertEquals(input.datumY() - (bin + 0.5D) * input.binHeight(), target.y());
        assertEquals(3.086D, target.intensity(), 1e-6);
        assertTrue(target.candidates().stream().anyMatch(c -> c.oreId().equals(diamond.oreId())));
        assertEquals(
                SurveyTarget.Detail.FOOTPRINT,
                deposit(
                                SurveyInterpretation.interpret(
                                        input,
                                        output,
                                        deposits,
                                        VanillaOres.table(),
                                        diamond.oreId()))
                        .detail());
        assertTrue(
                LidarExtraction.anomalies(input, output, List.of(target)).stream()
                        .anyMatch(point -> point.sample().object() == 1));

        // The same slightly weaker echo is admitted only by a matching priority and does not
        // remove the ordinary, stronger shallow reflection.
        int[] patch = {cell, cell + bins, cell + resolution * bins, cell + (resolution + 1) * bins};
        for (int sample : patch) volume[sample] = -2.95F;
        var normal = SurveyInterpretation.interpret(input, output, deposits, VanillaOres.table());
        assertTrue(normal.stream().noneMatch(t -> t.key() == DEPOSIT));
        var targeted =
                SurveyInterpretation.interpret(
                        input, output, deposits, VanillaOres.table(), diamond.oreId());
        var weakLead = deposit(targeted);
        assertEquals(2.95D, weakLead.intensity(), 1e-6);
        assertTrue(weakLead.candidates().stream().anyMatch(c -> c.oreId().equals(diamond.oreId())));
        assertTrue(
                targeted.stream().anyMatch(t -> t.intensity() > 5.0D),
                "Priority removed ordinary echoes");
        int leadIndex = targeted.indexOf(weakLead) + 1;
        assertTrue(
                LidarExtraction.anomalies(input, output, targeted, true).stream()
                        .anyMatch(point -> point.sample().object() == leadIndex),
                "Weak lead has no mapped echo");
        volume[patch[3]] *= -1.0F;
        assertTrue(
                SurveyInterpretation.interpret(
                                input, output, deposits, VanillaOres.table(), diamond.oreId())
                        .stream()
                        .noneMatch(t -> t.key() == DEPOSIT));
        volume[cell] = -3.0860F;
        volume[cell + bins] = -3.0844F;
        volume[cell + resolution * bins] = -3.0814F;
        volume[cell + (resolution + 1) * bins] = -3.0804F;

        // One isolated cell, or neighbours with inconsistent polarity, are not a reflection.
        volume[cell + (resolution + 1) * bins] *= -1.0F;
        assertTrue(
                SurveyInterpretation.interpret(input, output, deposits, VanillaOres.table())
                        .stream()
                        .noneMatch(t -> t.key() == DEPOSIT));
        volume[cell + (resolution + 1) * bins] *= -1.0F;
        depthSources[cell] = SeismicForwardModel.SOURCE_NONE;
        assertTrue(
                SurveyInterpretation.interpret(input, output, deposits, VanillaOres.table())
                        .stream()
                        .noneMatch(t -> t.key() == DEPOSIT));
    }

    @Test
    void interpretationIsDeterministic() {
        assertEquals(interpret(2), interpret(2));
    }
}
