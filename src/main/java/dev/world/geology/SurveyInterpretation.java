package dev.world.geology;

import dev.world.geology.ore.OreIdentification;
import dev.world.geology.ore.OreSignature;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Turns a processed survey into {@link SurveyTarget}s: each picked anomaly is traced to the model
 * element that produced it, measured with the errors of the installed equipment and identified
 * against the ore table. What the result may reveal grows with the upgrade level — ore classes,
 * then names; a footprint, then an outline, then the deposit's own lens — but every value stays a
 * measurement: positions carry the survey's positioning error and probabilities its noise.
 */
public final class SurveyInterpretation {
    public static final int MAXIMUM_CANDIDATES = 5;
    public static final double MINIMUM_PROBABILITY = 0.02D;

    private static final int MAXIMUM_REGIONAL_TARGETS = 32;
    private static final int EXTRA_PRIORITY_TARGETS = 8;
    private static final long IDENTIFICATION_SALT = 0x4944454E54L;

    private SurveyInterpretation() {}

    public static List<SurveyTarget> interpret(
            SurveyInput input,
            SeismicForwardModel.Output output,
            Set<Long> deposits,
            List<OreSignature> table) {
        return interpret(input, output, deposits, table, "");
    }

    public static List<SurveyTarget> interpret(
            SurveyInput input,
            SeismicForwardModel.Output output,
            Set<Long> deposits,
            List<OreSignature> table,
            String focusOre) {
        Set<String> focusOres =
                ScannerUpgrade.namesOres(input.level()) ? OreFocus.decode(focusOre) : Set.of();
        boolean focused = !focusOres.isEmpty();
        boolean regional = input.mode() == SurveyMode.REGIONAL;
        int targetLimit = regional ? MAXIMUM_REGIONAL_TARGETS : SurveyAnomalies.MAXIMUM_ANOMALIES;
        int candidateLimit =
                regional ? SurveyTarget.MAXIMUM_REGIONAL_CANDIDATES : MAXIMUM_CANDIDATES;
        SurveyMap map = output.map();
        int level = input.level();
        double velocityError = SeismicForwardModel.velocityError(input);
        boolean depthKnown = ScannerUpgrade.resolvesDepth(input.mode(), level);
        double depthError = map.metrics() == null ? 0.0D : map.metrics().depthError();
        List<SurveyTarget> targets = new ArrayList<>();
        List<SurveyTarget> extra = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        // The cap applies to targets, not peaks: a large zone raises several peaks that collapse
        // into one target and must not crowd weaker sources out of the list.
        List<Pick> picks = new ArrayList<>();
        for (SurveyAnomalies.Anomaly anomaly : SurveyAnomalies.find(map, null, Integer.MAX_VALUE)) {
            int index = map.indexAt(anomaly.x(), anomaly.z());
            if (index >= 0) {
                picks.add(
                        new Pick(
                                anomaly,
                                index,
                                output.sources()[index],
                                map.depthY()[index],
                                false,
                                false));
            }
        }
        picks.addAll(coherentPicks(input, output, deposits, focused));
        if (regional) {
            // Reserve the interpretation budget for measured deposits before strong background.
            // Raw seismic points remain visible even when their peak has no interpreted object.
            picks.sort(
                    Comparator.comparing(Pick::weak)
                            .thenComparing(pick -> !depositPick(pick, input, deposits))
                            .thenComparing(Pick::coherent)
                            .thenComparingDouble(pick -> -pick.anomaly().intensity()));
        }
        for (Pick pick : picks) {
            boolean ordinary = !pick.weak() && targets.size() < targetLimit;
            if (!ordinary && (!focused || extra.size() >= EXTRA_PRIORITY_TARGETS)) {
                if (targets.size() >= targetLimit) break;
                continue;
            }
            SurveyAnomalies.Anomaly anomaly = pick.anomaly();
            int index = pick.pixel();
            int source = pick.source();
            SubsurfaceBody body = source >= 0 ? input.bodies().get(source) : null;
            long key = body == null ? 0L : body.key();
            if (key != 0L && seen.contains(key)) {
                // Several peaks of one large zone: the strongest accepted one describes it.
                continue;
            }
            double measuredY = pick.depth();
            double[] truth = truth(body, source, anomaly);
            OreIdentification.Precision precision =
                    OreIdentification.Precision.field(
                            level, anomaly.intensity(), input.pixelSize());
            double depthSigma =
                    Math.hypot(
                            input.binHeight() / Math.sqrt(12.0D),
                            Math.max(1.0D, input.datumY() - measuredY) * depthError);
            OreIdentification.Observation observation =
                    OreIdentification.measure(
                            truth,
                            measuredY,
                            depthKnown,
                            precision,
                            SeedHash.combine(
                                    input.noiseSeed(),
                                    key != 0L ? key : index,
                                    IDENTIFICATION_SALT));
            OreIdentification.Result result =
                    OreIdentification.identifyField(
                            observation,
                            table,
                            y -> NaturalGeology.host(input.setting(), y),
                            input.setting(),
                            precision,
                            depthSigma);
            if (!ScannerUpgrade.namesOres(level)) {
                result = result.byCategory();
            }
            List<OreIdentification.Candidate> baseline =
                    regional
                            ? regionalCandidates(result)
                            : result.top(MAXIMUM_CANDIDATES, MINIMUM_PROBABILITY).candidates();
            List<OreIdentification.Candidate> priority =
                    focused
                            ? priorityCandidates(
                                    result, focusOres, regional && !pick.weak(), candidateLimit)
                            : List.of();
            // The normal report is still produced, even if its ore is not on the priority list.
            // A weaker coherent echo or an extra target can only enter with a credible match.
            if (!ordinary && priority.isEmpty()) continue;
            if (key != 0L) seen.add(key);
            List<OreIdentification.Candidate> shortlist =
                    combineCandidates(baseline, priority, candidateLimit);
            List<SurveyTarget.Candidate> candidates = new ArrayList<>();
            for (OreIdentification.Candidate candidate : shortlist) {
                candidates.add(SurveyTarget.Candidate.of(candidate));
            }
            // A coherent echo hidden under a stronger unrelated map echo is only a measured
            // footprint; when its map pixel belongs to the same deposit, resolve its geometry.
            SubsurfaceBody shape = body;
            if (pick.coherent() && body != null) {
                int mapped = output.sources()[pick.pixel()];
                if (mapped < 0 || input.bodies().get(mapped).key() != key) shape = null;
            }
            (ordinary ? targets : extra)
                    .add(
                            geometry(
                                    input,
                                    anomaly,
                                    shape,
                                    key,
                                    depthKnown ? measuredY : Double.NaN,
                                    depthError,
                                    velocityError,
                                    candidates,
                                    result.oreProbability()));
        }
        if (focused) {
            targets.addAll(extra);
            targets.sort(
                    Comparator.comparingDouble(
                                    (SurveyTarget target) -> -focusProbability(target, focusOres))
                            .thenComparingDouble(target -> -target.intensity()));
            return List.copyOf(targets);
        }
        return List.copyOf(targets);
    }

    static List<OreIdentification.Candidate> priorityCandidates(
            OreIdentification.Result result, Set<String> ores, boolean regional, int limit) {
        double bestEvidence = bestOreEvidence(result);
        return result.candidates().stream()
                .filter(
                        candidate ->
                                candidate.ore() != null
                                        && ores.contains(candidate.oreId())
                                        && (credibleFocus(result, candidate, bestEvidence)
                                                || regional
                                                        && credibleRegional(
                                                                result, candidate, bestEvidence)))
                .limit(limit)
                .toList();
    }

    private static List<OreIdentification.Candidate> combineCandidates(
            List<OreIdentification.Candidate> ordinary,
            List<OreIdentification.Candidate> priority,
            int limit) {
        if (priority.isEmpty()) return ordinary;
        List<OreIdentification.Candidate> shortlist = new ArrayList<>();
        // A faint priority match must not erase the strongest ordinary explanation.
        if (!ordinary.isEmpty()) shortlist.add(ordinary.getFirst());
        for (var group : List.of(priority, ordinary)) {
            for (var candidate : group) {
                if (shortlist.size() >= limit) break;
                if (!shortlist.contains(candidate)) shortlist.add(candidate);
            }
        }
        shortlist.sort(
                Comparator.comparingDouble(OreIdentification.Candidate::probability).reversed());
        return shortlist;
    }

    static List<OreIdentification.Candidate> regionalCandidates(OreIdentification.Result result) {
        List<OreIdentification.Candidate> shortlist =
                new ArrayList<>(result.top(MAXIMUM_CANDIDATES, MINIMUM_PROBABILITY).candidates());
        if (result.oreProbability() < 0.25D) return shortlist;
        double bestEvidence = bestOreEvidence(result);
        // Keep the main posterior hypotheses, then let compatible rare signatures compete on fit.
        // Leave the actual probabilities alone; this is a wider report, not stronger evidence.
        result.candidates().stream()
                .filter(c -> credibleRegional(result, c, bestEvidence) && !shortlist.contains(c))
                .sorted(Comparator.comparingDouble(SurveyInterpretation::oreEvidence).reversed())
                .limit(SurveyTarget.MAXIMUM_REGIONAL_CANDIDATES - shortlist.size())
                .toList()
                .forEach(shortlist::add);
        return shortlist;
    }

    private static boolean credibleRegional(
            OreIdentification.Result result,
            OreIdentification.Candidate candidate,
            double bestEvidence) {
        double evidence = oreEvidence(candidate);
        return result.oreProbability() >= 0.25D
                && candidate.ore() != null
                && candidate.probability() >= 0.0001D
                && evidence >= bestEvidence * 0.25D
                && evidence >= result.oreProbability();
    }

    private static boolean depositPick(Pick pick, SurveyInput input, Set<Long> deposits) {
        return pick.source() >= 0 && deposits.contains(input.bodies().get(pick.source()).key());
    }

    private record Pick(
            SurveyAnomalies.Anomaly anomaly,
            int pixel,
            int source,
            double depth,
            boolean coherent,
            boolean weak) {}

    /** A weak echo needs a complete patch of like-signed samples at the same measured depth. */
    static boolean hasCoherentPatch(float[] volume, int resolution, int bins, int pixel, int bin) {
        return hasCoherentPatch(
                volume, resolution, bins, pixel, bin, SeismicForwardModel.MINIMUM_COHERENT_ECHO);
    }

    static boolean hasCoherentPatch(
            float[] volume, int resolution, int bins, int pixel, int bin, float threshold) {
        float peak = volume[pixel * bins + bin];
        float sign = Math.signum(peak);
        if (!(peak * sign >= threshold)) return false;
        int column = pixel % resolution;
        int row = pixel / resolution;
        for (int dz : PATCH_OFFSETS) {
            for (int dx : PATCH_OFFSETS) {
                if (column + dx < 0
                        || column + dx >= resolution
                        || row + dz < 0
                        || row + dz >= resolution) continue;
                int horizontal = (pixel + dx) * bins + bin;
                int vertical = (pixel + dz * resolution) * bins + bin;
                int diagonal = (pixel + dz * resolution + dx) * bins + bin;
                if (volume[horizontal] * sign >= threshold
                        && volume[vertical] * sign >= threshold
                        && volume[diagonal] * sign >= threshold) return true;
            }
        }
        return false;
    }

    private static final int[] PATCH_OFFSETS = {-1, 1};

    private static List<Pick> coherentPicks(
            SurveyInput input,
            SeismicForwardModel.Output output,
            Set<Long> deposits,
            boolean includeWeak) {
        int[] sources = output.depthSources();
        if (sources.length == 0 || deposits.isEmpty()) return List.of();
        SurveyMap map = output.map();
        float[] volume = output.volume();
        int bins = output.bins();
        int resolution = map.resolution();
        boolean[] mineral = new boolean[input.bodies().size()];
        for (int i = 0; i < mineral.length; i++) {
            SubsurfaceBody body = input.bodies().get(i);
            mineral[i] =
                    (body.kind() == SubsurfaceBody.Kind.ORE_BODY
                                    || body.kind() == SubsurfaceBody.Kind.MINERALIZED_HALO)
                            && deposits.contains(body.key());
        }
        int[] best = new int[mineral.length];
        java.util.Arrays.fill(best, -1);
        for (int cell = 0; cell < sources.length; cell++) {
            int source = sources[cell];
            if (source < 0 || !mineral[source]) continue;
            int previous = best[source];
            boolean ordinary = hasCoherentPatch(volume, resolution, bins, cell / bins, cell % bins);
            if (!ordinary
                    && !(includeWeak
                            && hasCoherentPatch(
                                    volume,
                                    resolution,
                                    bins,
                                    cell / bins,
                                    cell % bins,
                                    SeismicForwardModel.PRIORITY_COHERENT_ECHO))) continue;
            boolean previousOrdinary =
                    previous >= 0
                            && hasCoherentPatch(
                                    volume, resolution, bins, previous / bins, previous % bins);
            if (previous < 0
                    || ordinary && !previousOrdinary
                    || ordinary == previousOrdinary
                            && Math.abs(volume[cell]) > Math.abs(volume[previous])) {
                best[source] = cell;
            }
        }
        List<Pick> result = new ArrayList<>();
        for (int source = 0; source < best.length; source++) {
            int cell = best[source];
            if (cell < 0) continue;
            int pixel = cell / bins;
            int bin = cell % bins;
            double x = map.pixelX(pixel % resolution);
            double z = map.pixelZ(pixel / resolution);
            double depth = input.datumY() - (bin + 0.5D) * input.binHeight();
            double wavelength =
                    SeismicMath.wavelength(
                            NaturalGeology.host(input.setting(), depth).velocity(),
                            input.mode().frequency());
            double fresnel = SeismicMath.fresnelRadius(wavelength, input.datumY() - depth);
            SeismicForwardModel.ArrayView array = SeismicForwardModel.arrayAt(input, x, z);
            int positionError =
                    (int)
                            Math.ceil(
                                    ArrayGeometry.lateralSigma(
                                            fresnel,
                                            array.geophoneReceivers(),
                                            array.coverage(),
                                            input.pixelSize()));
            // The measured footprint is all a weak response resolves, even at the highest upgrade.
            int radius = Math.max(1, (int) Math.ceil(input.pixelSize() * 1.15D));
            SurveyAnomalies.Anomaly anomaly =
                    new SurveyAnomalies.Anomaly(
                            x,
                            z,
                            Math.abs(volume[cell]),
                            input.mode().detailedAttributes() ? (int) Math.signum(volume[cell]) : 0,
                            (int) Math.round(depth),
                            0,
                            radius,
                            positionError,
                            0);
            boolean weak = !hasCoherentPatch(volume, resolution, bins, pixel, bin);
            result.add(new Pick(anomaly, pixel, source, depth, true, weak));
        }
        result.sort(
                Comparator.comparing(Pick::weak)
                        .thenComparingDouble(pick -> -pick.anomaly().intensity()));
        return result;
    }

    static OreIdentification.Candidate focusCandidate(OreIdentification.Result result, String ore) {
        for (OreIdentification.Candidate candidate : result.candidates()) {
            if (!ore.equals(candidate.oreId())) {
                continue;
            }
            return credibleFocus(result, candidate, bestOreEvidence(result)) ? candidate : null;
        }
        return null;
    }

    private static boolean credibleFocus(
            OreIdentification.Result result,
            OreIdentification.Candidate candidate,
            double bestEvidence) {
        double oreProbability = result.oreProbability();
        if (candidate.ore() == null || !(oreProbability >= 0.25D)) return false;
        double probability = candidate.probability();
        double evidence = oreEvidence(candidate);
        if (probability >= MINIMUM_PROBABILITY
                || (probability >= 0.005D && evidence >= 1.5D * oreProbability)) {
            return true;
        }
        // Unusually rare ores can have a tiny posterior even when the signal fits well.
        // Require strong evidence above their background share AND close to the best-fitting
        // mineral before accepting a sub-0.5% prospect. Keep the actual posterior unchanged.
        return probability > 0.0D
                && evidence >= 3.0D * oreProbability
                && evidence >= 0.5D * bestEvidence;
    }

    private static double bestOreEvidence(OreIdentification.Result result) {
        double best = 0.0D;
        for (OreIdentification.Candidate candidate : result.candidates()) {
            best = Math.max(best, oreEvidence(candidate));
        }
        return best;
    }

    private static double oreEvidence(OreIdentification.Candidate candidate) {
        double prior = candidate.ore() == null ? 0.0D : candidate.ore().prevalence();
        return prior > 0.0D ? candidate.probability() / prior : 0.0D;
    }

    private static double focusProbability(SurveyTarget target, Set<String> ores) {
        return target.candidates().stream()
                .filter(c -> ores.contains(c.oreId()))
                .mapToDouble(SurveyTarget.Candidate::probability)
                .max()
                .orElse(0.0D);
    }

    /** Simulate a material reading of the body that actually produced the picked echo. */
    private static double[] truth(
            SubsurfaceBody body, int source, SurveyAnomalies.Anomaly anomaly) {
        if (body != null) {
            return OreIdentification.truthOf(body);
        }
        if (source == SeismicForwardModel.SOURCE_CAVITY) {
            return OreIdentification.cavityTruth();
        }
        // Noise or the sum of many weak contributions: no intrinsic contrast to speak of.
        double sign = anomaly.polarity() != 0 ? anomaly.polarity() : 1.0D;
        return new double[] {0.004D * sign, 0.0D};
    }

    private static SurveyTarget geometry(
            SurveyInput input,
            SurveyAnomalies.Anomaly anomaly,
            SubsurfaceBody body,
            long key,
            double measuredY,
            double relativeDepthError,
            double velocityError,
            List<SurveyTarget.Candidate> candidates,
            double oreProbability) {
        int level = input.level();
        double positionError =
                anomaly.positionError()
                        * SeismicForwardModel.POSITION_ERROR_SCALE
                        * ScannerUpgrade.positionFactor(level);
        double x = anomaly.x();
        double z = anomaly.z();
        double y = measuredY;
        double radiusX = Math.max(1.0D, anomaly.radius());
        double radiusZ = radiusX;
        double angle = 0.0D;
        double thickness = Double.NaN;
        SurveyTarget.Detail detail = SurveyTarget.Detail.FOOTPRINT;
        if (body != null && ScannerUpgrade.resolvesOutline(level)) {
            SubsurfaceBody shape = body;
            detail = SurveyTarget.Detail.OUTLINE;
            if (ScannerUpgrade.resolvesCore(level)) {
                SubsurfaceBody core = coreOf(input, body);
                if (core != null) {
                    shape = core;
                    detail = SurveyTarget.Detail.CORE;
                }
            }
            SeismicForwardModel.BodyView view =
                    SeismicForwardModel.view(input, shape, velocityError);
            // The outline is only as sharp as the survey's lateral resolution.
            double blur = positionError * (detail == SurveyTarget.Detail.CORE ? 0.5D : 1.0D);
            x = view.x();
            z = view.z();
            radiusX = Math.sqrt(shape.radiusX() * shape.radiusX() + blur * blur);
            radiusZ = Math.sqrt(shape.radiusZ() * shape.radiusZ() + blur * blur);
            angle = shape.angle();
            if (Double.isFinite(measuredY)) {
                y = view.centerY();
            }
            if (detail == SurveyTarget.Detail.CORE) {
                thickness = Math.max(1.0D, view.topY() - view.bottomY());
            }
        }
        double depthError =
                Double.isFinite(y)
                        ? Math.max(1.0D, input.datumY() - y) * Math.max(0.0D, relativeDepthError)
                        : Double.NaN;
        return new SurveyTarget(
                key,
                x,
                y,
                z,
                radiusX,
                radiusZ,
                angle,
                thickness,
                positionError,
                depthError,
                anomaly.intensity(),
                anomaly.polarity(),
                level,
                detail,
                candidates,
                oreProbability);
    }

    /**
     * The zone whose response the map's points of {@code target} belong to. A resolved lens is far
     * smaller than the altered halo that makes most of its anomaly, so its points are matched
     * against the halo's outline as an {@link SurveyTarget.Detail#OUTLINE} survey would show it;
     * every other target is its own zone.
     */
    public static SurveyTarget responseZone(SurveyInput input, SurveyTarget target) {
        if (target.detail() != SurveyTarget.Detail.CORE || target.key() == 0L) {
            return target;
        }
        SubsurfaceBody halo = null;
        for (SubsurfaceBody body : input.bodies()) {
            if (body.key() == target.key() && body.kind() == SubsurfaceBody.Kind.MINERALIZED_HALO) {
                halo = body;
                break;
            }
        }
        if (halo == null) {
            return target;
        }
        SeismicForwardModel.BodyView view =
                SeismicForwardModel.view(input, halo, SeismicForwardModel.velocityError(input));
        double blur = target.positionError();
        return new SurveyTarget(
                target.key(),
                view.x(),
                target.depthKnown() ? view.centerY() : Double.NaN,
                view.z(),
                Math.sqrt(halo.radiusX() * halo.radiusX() + blur * blur),
                Math.sqrt(halo.radiusZ() * halo.radiusZ() + blur * blur),
                halo.angle(),
                Math.max(1.0D, view.topY() - view.bottomY()),
                target.positionError(),
                target.depthError(),
                target.intensity(),
                target.polarity(),
                target.level(),
                SurveyTarget.Detail.OUTLINE,
                target.candidates(),
                target.oreProbability());
    }

    /** The deposit lens that shares a halo's key, if the model has one. */
    private static SubsurfaceBody coreOf(SurveyInput input, SubsurfaceBody body) {
        if (body.kind() == SubsurfaceBody.Kind.ORE_BODY) {
            return body;
        }
        if (body.kind() != SubsurfaceBody.Kind.MINERALIZED_HALO) {
            return null;
        }
        for (SubsurfaceBody other : input.bodies()) {
            if (other.key() == body.key() && other.kind() == SubsurfaceBody.Kind.ORE_BODY) {
                return other;
            }
        }
        return null;
    }
}
