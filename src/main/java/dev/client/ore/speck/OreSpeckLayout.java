package dev.client.ore.speck;

import dev.world.level.levelgen.OreVisualStages;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import org.jetbrains.annotations.Nullable;

/**
 * Re-places the specks detected on an original ore texture onto a fresh 16x16 grid and derives
 * every fill state from that one plan, so states are nested: a poorer state is always a subset of a
 * richer one. That lets a faint trace of the initial state sit under the current state without
 * contradicting it. Several plans with different seeds give different arrangements of the same
 * specks.
 *
 * <p>A layout uses the resolution of its analysis; all areas, gaps and noise cells below are given
 * for 16x16 and scale with it, so a 32x32 resource pack gets a 28x28 inner area, two-pixel gaps and
 * so on.
 *
 * <ul>
 *   <li>Normal ({@code fill == 1}): each variant places original specks or connected pieces of them
 *       inside the inner 14x14 area, with the original pixel colors.
 *   <li>Depleted ({@code fill < 1}): whole specks disappear in a fixed random order, type 1 specks
 *       first, so the last ones left are always at least type 2. When that would be too coarse (too
 *       few specks, or one speck holding most of the ore) a smooth noise mask instead clips the
 *       specks pixel by pixel, so fragments inside the noise area get cut partially or completely.
 *   <li>Overfilled ({@code fill > 1}): extra specks, mostly of types 1-2, type 3 under stronger
 *       overfill and type 4 only rarely, may use the whole 16x16 area.
 * </ul>
 */
public final class OreSpeckLayout {
    public static final int BASE_SIZE = OreSpeckAnalysis.GRID;
    static final int NOISE_MODE_MAXIMUM_SPECKS = 3;
    static final double NOISE_MODE_DOMINANT_SHARE = 0.45D;
    private static final int BEST_CANDIDATE_SAMPLES = 3;

    /** Noise cell side on the 16x16 grid. */
    private static final int NOISE_CELL = 4;

    private static final OreSpeckType[] PLACEMENT_ORDER = {
        OreSpeckType.TYPE_4, OreSpeckType.TYPE_3, OreSpeckType.TYPE_2, OreSpeckType.TYPE_1
    };

    private enum Pattern {
        SCATTERED,
        CLUSTERED,
        CORNER,
        FRAGMENTED,
        DIAGONAL_POCKETS,
        TWO_CLUSTERS,
        WIDE_POCKETS,
        TALL_POCKETS,
        THREE_CLUSTERS,
        OFFSET_POCKETS,
        EDGE_POCKETS,
        STAGGERED_POCKETS;

        private static final Pattern[] BY_VARIANT = values();
    }

    private final int size;
    private final int baseCount;
    private final List<Placement> normal;

    /**
     * {@code keepRank[i]} is how many specks must remain before {@code normal[i]} becomes visible.
     */
    private final int[] keepRank;

    private final List<Placement> extras;
    private final boolean noiseMode;
    private final boolean pixelBudget;
    @Nullable private final java.util.function.IntFunction<ArgbImage> opening;

    /** Pixel indices of the normal state, most noise-resistant first (noise mode only). */
    private final int[] noiseOrder;

    private OreSpeckLayout(
            int size,
            int baseCount,
            List<Placement> normal,
            int[] keepRank,
            List<Placement> extras,
            boolean noiseMode,
            boolean pixelBudget,
            int[] noiseOrder,
            @Nullable java.util.function.IntFunction<ArgbImage> opening) {
        this.size = size;
        this.baseCount = baseCount;
        this.normal = List.copyOf(normal);
        this.keepRank = keepRank;
        this.extras = List.copyOf(extras);
        this.noiseMode = noiseMode;
        this.pixelBudget = pixelBudget;
        this.noiseOrder = noiseOrder;
        this.opening = opening;
    }

    /**
     * @param maximumFill the richest fill factor that will be requested; bounds how many extras are
     *     planned
     */
    public static OreSpeckLayout plan(OreSpeckAnalysis analysis, long seed, double maximumFill) {
        return plan(analysis, seed, maximumFill, Pattern.SCATTERED, false);
    }

    /** Cycles through different distributions within one model face group. */
    public static OreSpeckLayout planVariant(
            OreSpeckAnalysis analysis, long seed, double maximumFill, int variant) {
        return plan(
                analysis,
                seed,
                maximumFill,
                Pattern.BY_VARIANT[Math.floorMod(variant, Pattern.BY_VARIANT.length)],
                true);
    }

    /** Returns an empty list for specks or projected shapes that have a transparent footprint. */
    public static List<OreSpeckLayout> connectedVariants(OreSpeckAnalysis analysis, long seed) {
        ArgbImage face = analysis.proceduralTexture();
        if (face == null || !OreConnectedSurface.supports(face)) return List.of();
        return OreConnectedSurface.build(face, seed).stream()
                .map(
                        surface ->
                                new OreSpeckLayout(
                                        analysis.resolution(),
                                        0,
                                        List.of(),
                                        new int[0],
                                        List.of(),
                                        false,
                                        true,
                                        new int[0],
                                        surface::render))
                .toList();
    }

    public static int connectedVariantFor(int u, int v, int plane, int sideSalt) {
        return OreConnectedSurface.variant(u, v, plane, sideSalt);
    }

    private static OreSpeckLayout plan(
            OreSpeckAnalysis analysis,
            long seed,
            double maximumFill,
            Pattern pattern,
            boolean pixelBudget) {
        Random random = new Random(seed);
        int size = analysis.resolution();
        ArgbImage proceduralTexture = analysis.proceduralTexture();
        if (proceduralTexture != null) {
            return new OreSpeckLayout(
                    size,
                    0,
                    List.of(),
                    new int[0],
                    List.of(),
                    false,
                    pixelBudget,
                    new int[0],
                    new OreExposure(proceduralTexture, seed, pattern.ordinal())::render);
        }
        Grid grid = new Grid(size, PlacementBias.forPattern(pattern, size, random));
        int minimumFragmentSize = OreSpeckType.TYPE_2.minimumPixels(size);
        List<OreSpeck> templates = new ArrayList<>(analysis.total());
        for (OreSpeckType type : PLACEMENT_ORDER) {
            List<OreSpeck> ofType = new ArrayList<>(analysis.specksOf(type));
            Collections.shuffle(ofType, random);
            for (OreSpeck speck : ofType) {
                int targetSize =
                        switch (pattern) {
                            case FRAGMENTED -> Math.max(minimumFragmentSize, speck.size() / 2);
                            case DIAGONAL_POCKETS,
                                            WIDE_POCKETS,
                                            TALL_POCKETS,
                                            OFFSET_POCKETS,
                                            EDGE_POCKETS,
                                            STAGGERED_POCKETS ->
                                    OreSpeckType.TYPE_3.maximumPixels(size);
                            default -> speck.size();
                        };
                templates.addAll(speck.partition(targetSize, random));
            }
        }
        if (pixelBudget) {
            templates.sort(Comparator.comparingInt(OreSpeck::size).reversed());
        }
        List<Placement> normal = grid.placeNormal(templates, random);
        int baseCount = templates.size();

        // Visible specks (type 2 and larger) stay longest; 1-2 pixel specks are only an addition on
        // top of them, so a nearly empty block never shows a couple of lone pixels.
        List<Integer> visible = new ArrayList<>();
        List<Integer> tiny = new ArrayList<>();
        for (int index = 0; index < normal.size(); index++) {
            (normal.get(index).speck().type() == OreSpeckType.TYPE_1 ? tiny : visible).add(index);
        }
        Collections.shuffle(visible, random);
        Collections.shuffle(tiny, random);
        List<Integer> removal = new ArrayList<>(visible);
        removal.addAll(tiny);
        int[] keepRank = new int[normal.size()];
        for (int rank = 0; rank < removal.size(); rank++) {
            keepRank[removal.get(rank)] = rank;
        }

        List<Placement> extras =
                placeExtras(analysis, maximumFill, random, grid, baseCount, pixelBudget);

        boolean noiseMode = useNoiseMode(normal);
        int[] noiseOrder =
                pixelBudget
                        ? balancedPixelOrder(normal, analysis.totalPixels(), size, random)
                        : noiseMode ? noiseOrder(normal, random, size) : new int[0];
        return new OreSpeckLayout(
                size,
                baseCount,
                normal,
                keepRank,
                extras,
                noiseMode,
                pixelBudget,
                noiseOrder,
                null);
    }

    private static List<Placement> placeExtras(
            OreSpeckAnalysis analysis,
            double maximumFill,
            Random random,
            Grid grid,
            int baseCount,
            boolean pixelBudget) {
        List<Placement> extras = new ArrayList<>();
        if (baseCount == 0) {
            return extras;
        }
        int basePixels = analysis.totalPixels();
        int remaining = pixelBudget ? extraPixels(maximumFill, basePixels, grid.size) : 0;
        int count = extrasFor(maximumFill, baseCount);
        for (int index = 0; pixelBudget ? remaining > 0 : index < count; index++) {
            OreSpeck template = extraTemplate(analysis, index, baseCount, random);
            if (pixelBudget && template.size() > remaining) {
                template = template.cropped(remaining, random);
            }
            Placement placement = grid.place(template, true, random);
            if (pixelBudget && placement == null) {
                placement = grid.place(template.cropped(1, random), true, random);
            }
            if (placement != null) {
                extras.add(placement);
                remaining -= placement.speck().size();
            } else if (pixelBudget) {
                break;
            }
        }
        return extras;
    }

    private static int extraPixels(double fill, int basePixels, int size) {
        long targetCoverage = Math.round(fill * basePixels);
        return (int) Math.max(0, Math.min(size * size, targetCoverage) - basePixels);
    }

    /**
     * Whole-speck removal is too coarse with very few specks, or when one speck holds most of the
     * ore.
     */
    static boolean useNoiseMode(List<Placement> normal) {
        if (normal.isEmpty()) {
            return false;
        }
        if (normal.size() <= NOISE_MODE_MAXIMUM_SPECKS) {
            return true;
        }
        int total = 0;
        int largest = 0;
        for (Placement placement : normal) {
            total += placement.speck().size();
            largest = Math.max(largest, placement.speck().size());
        }
        return largest > total * NOISE_MODE_DOMINANT_SHARE;
    }

    /** Number of whole specks shown for a depleted fill; never zero while any ore remains. */
    static int keptFor(double fill, int count) {
        if (count == 0 || fill <= 0.0D) {
            return 0;
        }
        if (fill >= 1.0D) {
            return count;
        }
        return Math.max(1, Math.min(count, (int) Math.round(fill * count)));
    }

    static int extrasFor(double fill, int baseCount) {
        if (fill <= 1.0D || baseCount == 0) {
            return 0;
        }
        return Math.max(1, (int) Math.round((fill - 1.0D) * baseCount));
    }

    /**
     * Extras appear in sequence as the fill grows, so the type of the {@code index}-th extra is
     * decided by the fill at which it first appears: early extras are small, later ones may be type
     * 3, very late ones occasionally type 4.
     */
    private static OreSpeck extraTemplate(
            OreSpeckAnalysis analysis, int index, int baseCount, Random random) {
        double appearsAt = 1.0D + (index + 1.0D) / baseCount;
        double[] weights = {
            0.55D,
            0.45D,
            appearsAt > 1.5D ? Math.min(0.35D, 0.7D * (appearsAt - 1.5D)) : 0.0D,
            appearsAt >= 1.9D ? 0.05D : 0.0D
        };
        double roll = random.nextDouble() * Arrays.stream(weights).sum();
        OreSpeckType type = OreSpeckType.TYPE_1;
        for (int candidate = 0; candidate < weights.length; candidate++) {
            roll -= weights[candidate];
            if (roll < 0.0D) {
                type = OreSpeckType.values()[candidate];
                break;
            }
        }
        return templateOfType(analysis, type, random);
    }

    /**
     * An original speck of that type; otherwise a connected piece of a larger one; otherwise the
     * next smaller type.
     */
    static OreSpeck templateOfType(OreSpeckAnalysis analysis, OreSpeckType type, Random random) {
        int resolution = analysis.resolution();
        for (int ordinal = type.ordinal(); ordinal >= 0; ordinal--) {
            OreSpeckType candidateType = OreSpeckType.values()[ordinal];
            List<OreSpeck> originals = analysis.specksOf(candidateType);
            if (!originals.isEmpty()) {
                return originals.get(random.nextInt(originals.size()));
            }

            List<OreSpeck> larger =
                    analysis.specks().stream()
                            .filter(speck -> speck.size() > candidateType.maximumPixels(resolution))
                            .toList();
            if (!larger.isEmpty() && candidateType != OreSpeckType.TYPE_4) {
                OreSpeck source = larger.get(random.nextInt(larger.size()));
                int minimum = candidateType.minimumPixels(resolution);
                int span = candidateType.maximumPixels(resolution) - minimum + 1;
                return source.cropped(minimum + random.nextInt(span), random);
            }
        }
        return analysis.specks().isEmpty() ? null : analysis.specks().get(0);
    }

    private static int[] noiseOrder(List<Placement> normal, Random random, int size) {
        int cell = NOISE_CELL * scaleOf(size);
        int lattice = size / cell + 1;
        double[] values = new double[lattice * lattice];
        for (int index = 0; index < values.length; index++) {
            values[index] = random.nextDouble();
        }

        List<int[]> pixels = new ArrayList<>();
        for (Placement placement : normal) {
            for (int pixel = 0; pixel < placement.speck().size(); pixel++) {
                int x = placement.x() + placement.speck().pixelX(pixel);
                int y = placement.y() + placement.speck().pixelY(pixel);
                double value = smoothNoise(values, lattice, (x + 0.5D) / cell, (y + 0.5D) / cell);
                pixels.add(new int[] {y * size + x, (int) Math.round(value * 1_000_000)});
            }
        }
        pixels.sort(
                Comparator.<int[]>comparingInt(entry -> -entry[1])
                        .thenComparingInt(entry -> entry[0]));
        return pixels.stream().mapToInt(entry -> entry[0]).toArray();
    }

    private static int[] balancedPixelOrder(
            List<Placement> normal, int pixelCount, int size, Random random) {
        int[] exposed = sparseCores(normal, pixelCount, size);
        long[] ranks = new long[pixelCount];
        int index = 0;
        for (int fragment = 0; fragment < normal.size(); fragment++) {
            Placement placement = normal.get(fragment);
            int[] growth = placement.speck().growthOrder();
            double offset = 0.25D + random.nextDouble() * 0.5D;
            for (int rank = 0; rank < growth.length; rank++) {
                // Start with a few connected cores. Additional pixels are interleaved by
                // each fragment's visible share to keep the later stages spread out.
                long progress =
                        rank < exposed[fragment]
                                ? rank - (long) pixelCount
                                : Math.round((rank + offset) * 1_000_000D / growth.length);
                ranks[index++] = (progress << 32) | pixelIndex(placement, growth[rank], size);
            }
        }
        Arrays.sort(ranks);
        return Arrays.stream(ranks).mapToInt(rank -> (int) rank).toArray();
    }

    private static int[] sparseCores(List<Placement> normal, int pixelCount, int size) {
        int[] exposed = new int[normal.size()];
        int budget = (int) Math.round(pixelCount * OreVisualStages.fillFactor(0));
        if (budget < 2) {
            return exposed;
        }
        int areaScale = OreSpeckType.areaScale(size);
        int coreCount =
                Math.min(
                        normal.size(),
                        Math.max(1, Math.min(4, (budget + 2 * areaScale) / (4 * areaScale))));
        List<Placement> centers = new ArrayList<>(coreCount);
        for (int core = 0; core < coreCount; core++) {
            int quota = budget / coreCount + (core < budget % coreCount ? 1 : 0);
            int best = -1;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (int index = 0; index < normal.size(); index++) {
                if (exposed[index] != 0) {
                    continue;
                }
                Placement candidate = normal.get(index);
                int coverage = Math.min(quota, candidate.speck().size());
                double score = coverage * size * 4.0D + coreSpacing(candidate, centers, size);
                if (score > bestScore) {
                    best = index;
                    bestScore = score;
                }
            }
            Placement chosen = normal.get(best);
            exposed[best] = Math.min(quota, chosen.speck().size());
            centers.add(chosen);
        }
        return exposed;
    }

    private static double coreSpacing(Placement candidate, List<Placement> centers, int size) {
        if (centers.isEmpty()) {
            return candidate.speck().size() / (double) (size * size);
        }
        double x = candidate.x() + candidate.speck().width() / 2.0D;
        double y = candidate.y() + candidate.speck().height() / 2.0D;
        double nearest = Double.POSITIVE_INFINITY;
        for (Placement chosen : centers) {
            double dx = x - chosen.x() - chosen.speck().width() / 2.0D;
            double dy = y - chosen.y() - chosen.speck().height() / 2.0D;
            nearest = Math.min(nearest, Math.hypot(dx, dy));
        }
        return nearest;
    }

    private static double smoothNoise(double[] values, int lattice, double x, double y) {
        int cellX = Math.min(lattice - 2, (int) Math.floor(x));
        int cellY = Math.min(lattice - 2, (int) Math.floor(y));
        double fractionX = smoothstep(x - cellX);
        double fractionY = smoothstep(y - cellY);
        double top =
                lerp(
                        values[cellY * lattice + cellX],
                        values[cellY * lattice + cellX + 1],
                        fractionX);
        double bottom =
                lerp(
                        values[(cellY + 1) * lattice + cellX],
                        values[(cellY + 1) * lattice + cellX + 1],
                        fractionX);
        return lerp(top, bottom, fractionY);
    }

    private static double smoothstep(double value) {
        return value * value * (3.0D - 2.0D * value);
    }

    private static double lerp(double from, double to, double progress) {
        return from + (to - from) * progress;
    }

    /**
     * Fewest whole specks that together reach a type 2 speck's size. Normally that is the single
     * first speck, which is type 2 or larger; it only grows for textures made of 1-2 pixel specks
     * alone.
     */
    private int minimumVisibleCount() {
        OreSpeck[] byRank = new OreSpeck[normal.size()];
        for (int index = 0; index < normal.size(); index++) {
            byRank[keepRank[index]] = normal.get(index).speck();
        }
        int pixels = 0;
        for (int rank = 0; rank < byRank.length; rank++) {
            pixels += byRank[rank].size();
            if (pixels >= OreSpeckType.TYPE_2.minimumPixels(size)) {
                return rank + 1;
            }
        }
        return byRank.length;
    }

    /** Specks visible at this fill factor, in placement order (normal ones first, then extras). */
    public List<Placement> placementsFor(double fill) {
        if (fill <= 0.0D || normal.isEmpty()) {
            return List.of();
        }

        List<Placement> result = new ArrayList<>(normal.size() + extras.size());
        int kept =
                noiseMode
                        ? normal.size()
                        : Math.max(keptFor(fill, normal.size()), minimumVisibleCount());
        for (int index = 0; index < normal.size(); index++) {
            if (keepRank[index] < kept) {
                result.add(normal.get(index));
            }
        }
        result.addAll(extras.subList(0, Math.min(extras.size(), extrasFor(fill, baseCount))));
        return result;
    }

    public boolean hasProceduralOpening() {
        return opening != null;
    }

    public ArgbImage renderOreForStage(int stage) {
        return opening == null
                ? renderOre(OreVisualStages.fillFactor(stage))
                : opening.apply(OreVisualStages.clamp(stage));
    }

    public ArgbImage renderTraceForStage(int stage) {
        // Mining a solid ore surface exposes the host rock again.
        return opening == null
                ? renderTrace(OreVisualStages.fillFactor(stage))
                : ArgbImage.blank(size, size);
    }

    /** The speck overlay for this fill factor, in its original colors. */
    public ArgbImage renderOre(double fill) {
        if (pixelBudget) {
            return renderByCoverage(fill);
        }
        int[] pixels = new int[size * size];
        for (Placement placement : placementsFor(fill)) {
            OreSpeck speck = placement.speck();
            for (int pixel = 0; pixel < speck.size(); pixel++) {
                pixels[pixelIndex(placement, pixel, size)] = speck.pixelColor(pixel);
            }
        }

        if (noiseMode && fill > 0.0D && fill < 1.0D && noiseOrder.length > 0) {
            int minimum = Math.min(noiseOrder.length, OreSpeckType.TYPE_2.minimumPixels(size));
            int keep = Math.max(minimum, (int) Math.round(fill * noiseOrder.length));
            for (int rank = keep; rank < noiseOrder.length; rank++) {
                pixels[noiseOrder[rank]] = 0;
            }
        }
        return new ArgbImage(size, size, pixels);
    }

    private ArgbImage renderByCoverage(double fill) {
        int[] pixels = new int[size * size];
        if (fill <= 0.0D || normal.isEmpty()) {
            return new ArgbImage(size, size, pixels);
        }
        for (Placement placement : normal) {
            for (int pixel = 0; pixel < placement.speck().size(); pixel++) {
                pixels[pixelIndex(placement, pixel, size)] = placement.speck().pixelColor(pixel);
            }
        }
        int normalPixels = noiseOrder.length;
        if (fill < 1.0D) {
            int keep = Math.max(1, (int) Math.round(fill * normalPixels));
            for (int index = keep; index < normalPixels; index++) {
                pixels[noiseOrder[index]] = 0;
            }
        }
        int remaining = extraPixels(fill, normalPixels, size);
        for (Placement placement : extras) {
            int visible = Math.min(remaining, placement.speck().size());
            for (int pixel = 0; pixel < visible; pixel++) {
                pixels[pixelIndex(placement, pixel, size)] = placement.speck().pixelColor(pixel);
            }
            remaining -= visible;
            if (remaining == 0) {
                break;
            }
        }
        return new ArgbImage(size, size, pixels);
    }

    private static int pixelIndex(Placement placement, int pixel, int size) {
        return (placement.y() + placement.speck().pixelY(pixel)) * size
                + placement.x()
                + placement.speck().pixelX(pixel);
    }

    /**
     * The trace of this fill factor: exactly the pixels of {@link #renderOre}, with saturation
     * removed so the mined-out imprint carries no ore color, only its brightness.
     */
    public ArgbImage renderTrace(double fill) {
        int[] pixels = renderOre(fill).pixels();
        for (int index = 0; index < pixels.length; index++) {
            int color = pixels[index];
            if (ArgbImage.alpha(color) != 0) {
                int luminance =
                        (54 * ArgbImage.red(color)
                                        + 183 * ArgbImage.green(color)
                                        + 19 * ArgbImage.blue(color)
                                        + 128)
                                >> 8;
                pixels[index] = color & 0xFF000000 | luminance << 16 | luminance << 8 | luminance;
            }
        }
        return new ArgbImage(size, size, pixels);
    }

    /**
     * Which of {@code variants} arrangements a block face shows. With 8 variants the lattice {@code
     * x + 3y + 2z} gives any two blocks that touch by a side or an edge within one wall plane
     * different arrangements (every such step changes the sum by 1, 2, 3, 4, 5 or 6 mod 8), and a
     * random shift per 8x8x8 region breaks the lattice's repetition; only blocks across a region
     * border may occasionally coincide.
     */
    public static int variantFor(int x, int y, int z, int face, int variants) {
        long region =
                mix(
                        (long) Math.floorDiv(x, 8) * 0x9E3779B97F4A7C15L
                                ^ (long) Math.floorDiv(y, 8) * 0xC2B2AE3D27D4EB4FL
                                ^ (long) Math.floorDiv(z, 8) * 0x165667B19E3779F9L);
        long faceShift = mix(face * 0xD6E8FEB86659FD93L + 1L);
        return (int) Math.floorMod(x + 3L * y + 2L * z + region + faceShift, (long) variants);
    }

    /** Selects a solid-surface layout without shared phase along axes or diagonals. */
    public static int solidVariantFor(int x, int y, int z, int face, int variants) {
        long position =
                (long) x * 0x9E3779B97F4A7C15L
                        ^ (long) y * 0xC2B2AE3D27D4EB4FL
                        ^ (long) z * 0x165667B19E3779F9L
                        ^ (long) face * 0xD6E8FEB86659FD93L
                        ^ 0xA0761D6478BD642FL;
        return (int) Long.remainderUnsigned(mix(position), variants);
    }

    private static long mix(long value) {
        value = (value ^ (value >>> 31)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 29)) * 0x94D049BB133111EBL;
        return value ^ (value >>> 32);
    }

    /** Side of the generated textures, the resolution of the analysis. */
    public int size() {
        return size;
    }

    /** First coordinate of the inner area (1 on a 16x16 grid). */
    public int innerMin() {
        return scaleOf(size);
    }

    /** Exclusive end of the inner area (15 on a 16x16 grid). */
    public int innerMax() {
        return size - scaleOf(size);
    }

    private static int scaleOf(int size) {
        return Math.max(1, size / BASE_SIZE);
    }

    /** Number of specks planned for the normal fill before space constraints. */
    public int baseCount() {
        return baseCount;
    }

    public List<Placement> normalPlacements() {
        return normal;
    }

    public List<Placement> extraPlacements() {
        return extras;
    }

    public boolean noiseMode() {
        return noiseMode;
    }

    /** One speck at its final top-left position on the generated texture. */
    public record Placement(OreSpeck speck, int x, int y, boolean extra) {}

    /** Shapes the distribution of speck centers while Grid checks their actual outlines. */
    @FunctionalInterface
    private interface PlacementBias {
        double cost(double x, double y, int placed);

        @Nullable
        static PlacementBias forPattern(Pattern pattern, int size, Random random) {
            double[][] pockets =
                    switch (pattern) {
                        case SCATTERED, FRAGMENTED -> null;
                        case CLUSTERED -> new double[][] {{0.42D, 0.45D}, {0.72D, 0.67D}};
                        case CORNER ->
                                new double[][] {{0.24D, 0.24D}, {0.68D, 0.70D}, {0.31D, 0.56D}};
                        case DIAGONAL_POCKETS ->
                                new double[][] {{0.24D, 0.26D}, {0.76D, 0.68D}, {0.49D, 0.57D}};
                        case TWO_CLUSTERS -> new double[][] {{0.26D, 0.67D}, {0.76D, 0.27D}};
                        case WIDE_POCKETS ->
                                new double[][] {{0.22D, 0.36D}, {0.76D, 0.59D}, {0.52D, 0.28D}};
                        case TALL_POCKETS ->
                                new double[][] {{0.36D, 0.22D}, {0.59D, 0.76D}, {0.28D, 0.52D}};
                        case THREE_CLUSTERS ->
                                new double[][] {{0.25D, 0.27D}, {0.76D, 0.23D}, {0.53D, 0.73D}};
                        case OFFSET_POCKETS ->
                                new double[][] {
                                    {0.22D, 0.51D}, {0.46D, 0.22D}, {0.78D, 0.63D}, {0.39D, 0.76D}
                                };
                        case EDGE_POCKETS ->
                                new double[][] {
                                    {0.20D, 0.37D}, {0.69D, 0.21D}, {0.81D, 0.66D}, {0.40D, 0.77D}
                                };
                        case STAGGERED_POCKETS ->
                                new double[][] {
                                    {0.27D, 0.23D}, {0.79D, 0.38D}, {0.21D, 0.61D}, {0.63D, 0.77D}
                                };
                    };
            if (pockets == null) {
                return null;
            }
            boolean flipX = random.nextBoolean();
            boolean flipY = random.nextBoolean();
            for (double[] pocket : pockets) {
                pocket[0] = pocketPosition(pocket[0], size, flipX, random);
                pocket[1] = pocketPosition(pocket[1], size, flipY, random);
            }
            return (x, y, placed) -> {
                double[] target = pockets[placed % pockets.length];
                double dx = x - target[0];
                double dy = y - target[1];
                return (dx * dx + dy * dy) / size;
            };
        }

        private static double pocketPosition(
                double position, int size, boolean flip, Random random) {
            return ((flip ? 1.0D - position : position) + (random.nextDouble() - 0.5D) * 0.12D)
                    * size;
        }
    }

    /** Occupancy of the generated texture while specks are being placed. */
    private static final class Grid {
        private final int size;
        private final int scale;
        private final boolean[] occupied;
        private final List<double[]> centers = new ArrayList<>();
        @Nullable private final PlacementBias bias;
        private int paintedPixels;
        private int leftPixels;
        private int upperPixels;

        Grid(int size, @Nullable PlacementBias bias) {
            this.size = size;
            this.scale = scaleOf(size);
            this.occupied = new boolean[size * size];
            this.bias = bias;
        }

        List<Placement> placeNormal(List<OreSpeck> templates, Random random) {
            List<Placement> placements = new ArrayList<>(templates.size());
            for (OreSpeck speck : templates) {
                Placement placement = place(speck, false, random);
                if (placement == null) {
                    // The original coordinates always fit, even when a dense face defeats packing.
                    Arrays.fill(occupied, false);
                    centers.clear();
                    paintedPixels = 0;
                    leftPixels = 0;
                    upperPixels = 0;
                    placements.clear();
                    for (OreSpeck original : templates) {
                        mark(original, original.originX(), original.originY());
                        placements.add(
                                new Placement(
                                        original, original.originX(), original.originY(), false));
                    }
                    return placements;
                }
                placements.add(placement);
            }
            return placements;
        }

        /**
         * Normal specks prefer the inner 14x14 area with a one-pixel gap to other specks; extras
         * use the full 16x16. Each falls back step by step (full area, then touching allowed)
         * rather than being dropped.
         */
        Placement place(OreSpeck speck, boolean extra, Random random) {
            if (bias != null && !extra) {
                List<int[]> candidates = candidates(speck, 0, size, false);
                if (candidates.isEmpty()) {
                    return null;
                }
                int[] chosen = weightedCandidate(speck, candidates, random, bias, true);
                mark(speck, chosen[0], chosen[1]);
                return new Placement(speck, chosen[0], chosen[1], false);
            }
            int[][] attempts =
                    extra
                            ? new int[][] {{0, size, 1}, {0, size, 0}}
                            : new int[][] {
                                {scale, size - scale, 1},
                                {0, size, 1},
                                {scale, size - scale, 0},
                                {0, size, 0}
                            };
            for (int[] attempt : attempts) {
                List<int[]> candidates = candidates(speck, attempt[0], attempt[1], attempt[2] == 1);
                if (!candidates.isEmpty()) {
                    int[] chosen =
                            bias == null
                                    ? bestCandidate(speck, candidates, random)
                                    : weightedCandidate(speck, candidates, random, bias, false);
                    mark(speck, chosen[0], chosen[1]);
                    return new Placement(speck, chosen[0], chosen[1], extra);
                }
            }
            return null;
        }

        private List<int[]> candidates(OreSpeck speck, int minimum, int maximum, boolean keepGap) {
            List<int[]> candidates = new ArrayList<>();
            for (int y = minimum; y + speck.height() <= maximum; y++) {
                for (int x = minimum; x + speck.width() <= maximum; x++) {
                    if (fits(speck, x, y, keepGap)) {
                        candidates.add(new int[] {x, y});
                    }
                }
            }
            return candidates;
        }

        private boolean fits(OreSpeck speck, int x, int y, boolean keepGap) {
            int reach = keepGap ? scale : 0;
            for (int pixel = 0; pixel < speck.size(); pixel++) {
                int px = x + speck.pixelX(pixel);
                int py = y + speck.pixelY(pixel);
                for (int dy = -reach; dy <= reach; dy++) {
                    for (int dx = -reach; dx <= reach; dx++) {
                        int nx = px + dx;
                        int ny = py + dy;
                        if (nx >= 0
                                && ny >= 0
                                && nx < size
                                && ny < size
                                && occupied[ny * size + nx]) {
                            return false;
                        }
                    }
                }
            }
            return true;
        }

        /**
         * Best of a few random candidates by distance to already placed specks: random, but evenly
         * spread.
         */
        private int[] bestCandidate(OreSpeck speck, List<int[]> candidates, Random random) {
            int[] best = null;
            double bestDistance = -1.0D;
            for (int sample = 0; sample < BEST_CANDIDATE_SAMPLES; sample++) {
                int[] candidate = candidates.get(random.nextInt(candidates.size()));
                double centerX = candidate[0] + speck.width() / 2.0D;
                double centerY = candidate[1] + speck.height() / 2.0D;
                double nearest = Double.MAX_VALUE;
                for (double[] center : centers) {
                    double dx = center[0] - centerX;
                    double dy = center[1] - centerY;
                    nearest = Math.min(nearest, dx * dx + dy * dy);
                }
                if (nearest > bestDistance) {
                    bestDistance = nearest;
                    best = candidate;
                }
            }
            return best;
        }

        private int[] weightedCandidate(
                OreSpeck speck,
                List<int[]> candidates,
                Random random,
                PlacementBias bias,
                boolean preferGap) {
            int[] best = null;
            double bestCost = Double.POSITIVE_INFINITY;
            for (int[] candidate : candidates) {
                double x = candidate[0] + speck.width() / 2.0D;
                double y = candidate[1] + speck.height() / 2.0D;
                double cost =
                        bias.cost(x, y, centers.size())
                                + balanceCost(x, y)
                                + random.nextDouble() * scale;
                if (preferGap
                        && cost < bestCost
                        && !fits(speck, candidate[0], candidate[1], true)) {
                    cost += 2.5D * scale;
                }
                if (cost < bestCost) {
                    bestCost = cost;
                    best = candidate;
                }
            }
            return best;
        }

        private double balanceCost(double x, double y) {
            int xSide = x < size / 2.0D ? leftPixels : paintedPixels - leftPixels;
            int ySide = y < size / 2.0D ? upperPixels : paintedPixels - upperPixels;
            // Balance the overall silhouette while allowing each pocket to have its own density.
            int imbalance =
                    Math.max(0, 2 * xSide - paintedPixels) + Math.max(0, 2 * ySide - paintedPixels);
            return 7.0D * scale * imbalance / Math.max(1, paintedPixels);
        }

        private void mark(OreSpeck speck, int x, int y) {
            for (int pixel = 0; pixel < speck.size(); pixel++) {
                int px = x + speck.pixelX(pixel);
                int py = y + speck.pixelY(pixel);
                occupied[py * size + px] = true;
                if (px < size / 2) {
                    leftPixels++;
                }
                if (py < size / 2) {
                    upperPixels++;
                }
            }
            paintedPixels += speck.size();
            centers.add(new double[] {x + speck.width() / 2.0D, y + speck.height() / 2.0D});
        }
    }
}
