package dev.client.ore.speck;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import org.jetbrains.annotations.Nullable;

/**
 * Reads an original ore texture as a set of real ore specks.
 *
 * <p>Exact rock colors and small changes to an aligned rock background are excluded. Faint colors
 * outside the rock palette count only when connected to a stronger mineral color. An overlay
 * without a host contributes its visible pixels. An opaque surface with no reliable separation
 * provides the original image for a procedural opening.
 *
 * <p>The analysis runs at a chosen resolution, so high resolution resource packs keep their detail;
 * speck types still count pixels of the 16x16 grid (see {@link OreSpeckType#forSize(int, int)}).
 */
public final class OreSpeckAnalysis {
    public static final int GRID = OreSpeckType.BASE_RESOLUTION;

    /** Share of transparent pixels from which a texture is read as an ore overlay. */
    static final double OVERLAY_TRANSPARENT_SHARE = 0.25D;

    private static final double MINIMUM_POSITION_MATCH_SHARE = 0.25D;
    private static final double MINIMUM_PALETTE_MATCH_SHARE = 0.5D;
    private static final double ALIGNED_HOST_SHARE = 0.60D;
    private static final int POSITION_COLOR_TOLERANCE = 6;
    private static final int MINERAL_CORE_CONTRAST = 14;

    private static final int OPAQUE_ALPHA = 128;

    private final List<OreSpeck> specks;
    private final int[] countsByType;
    private final SortedMap<Integer, Integer> sizeHistogram;
    private final Source source;
    private final int resolution;
    @Nullable private final ArgbImage proceduralTexture;

    private OreSpeckAnalysis(
            List<OreSpeck> specks,
            Source source,
            int resolution,
            @Nullable ArgbImage proceduralTexture) {
        this.specks = List.copyOf(specks);
        this.source = source;
        this.resolution = resolution;
        this.proceduralTexture = proceduralTexture;
        this.countsByType = new int[OreSpeckType.values().length];
        TreeMap<Integer, Integer> histogram = new TreeMap<>();
        for (OreSpeck speck : specks) {
            countsByType[speck.type().ordinal()]++;
            histogram.merge(speck.size(), 1, Integer::sum);
        }
        this.sizeHistogram = Collections.unmodifiableSortedMap(histogram);
    }

    public static OreSpeckAnalysis empty() {
        return empty(GRID);
    }

    public static OreSpeckAnalysis empty(int resolution) {
        return new OreSpeckAnalysis(List.of(), Source.NONE, resolution, null);
    }

    /** Datapack opt-in for minerals whose colors happen to match a candidate host. */
    public static OreSpeckAnalysis solidSurface(ArgbImage image, int resolution) {
        ArgbImage normalized = image.normalized(resolution);
        for (int pixel : normalized.pixels()) {
            if (ArgbImage.alpha(pixel) >= OPAQUE_ALPHA) {
                return new OreSpeckAnalysis(List.of(), Source.PROCEDURAL, resolution, normalized);
            }
        }
        return empty(resolution);
    }

    /** Analysis on the 16x16 grid. */
    public static OreSpeckAnalysis analyze(ArgbImage ore, @Nullable ArgbImage host) {
        return analyze(ore, host, GRID);
    }

    /**
     * @param ore the original ore block texture (any size; brought to the target resolution)
     * @param host the original host rock, or {@code null} if it could not be identified
     * @param resolution side of the square grid the specks are read and later placed on
     */
    public static OreSpeckAnalysis analyze(
            ArgbImage ore, @Nullable ArgbImage host, int resolution) {
        return analyze(ore, host, resolution, false);
    }

    /** Empty space outside an opaque model silhouette is not transparent paint or a speck layer. */
    public static OreSpeckAnalysis analyze(
            ArgbImage ore, @Nullable ArgbImage host, int resolution, boolean opaqueModelGeometry) {
        ArgbImage normalizedOre = ore.normalized(resolution);
        int[] pixels = normalizedOre.pixels();
        Set<Integer> hostColors = host == null ? Set.of() : opaqueColors(host);
        int[] hostPixels = host == null ? null : host.normalized(resolution).pixels();
        boolean aligned = hostPixels != null && isAligned(pixels, hostPixels);
        boolean[] mask = new boolean[pixels.length];
        Map<Integer, Integer> contrast = new HashMap<>();
        int transparent = 0;
        int rockMatches = 0;
        int candidates = 0;
        for (int index = 0; index < pixels.length; index++) {
            int color = pixels[index];
            if (ArgbImage.alpha(color) < OPAQUE_ALPHA) {
                transparent++;
            } else if (hostColors.contains(color & 0xFFFFFF)
                    || aligned && closeColor(color, hostPixels[index])) {
                rockMatches++;
            } else {
                mask[index] = true;
                candidates++;
            }
        }

        int opaque = pixels.length - transparent;
        if (opaque == 0) {
            return empty(resolution);
        }
        boolean transparentOverlay =
                !opaqueModelGeometry && transparent >= pixels.length * OVERLAY_TRANSPARENT_SHARE;
        if (rockMatches < opaque * MINIMUM_POSITION_MATCH_SHARE) {
            if (!transparentOverlay) {
                return new OreSpeckAnalysis(
                        List.of(), Source.PROCEDURAL, resolution, normalizedOre);
            }
            // A mostly transparent layer carries its own mask when host evidence is weak.
            for (int index = 0; index < pixels.length; index++) {
                mask[index] = ArgbImage.alpha(pixels[index]) >= OPAQUE_ALPHA;
            }
            return fromSpecks(connectedSpecks(normalizedOre, mask), Source.OVERLAY, resolution);
        }
        List<OreSpeck> specks = new ArrayList<>();
        for (OreSpeck speck : connectedSpecks(normalizedOre, mask)) {
            int peak = peakContrast(speck, hostColors, contrast);
            if (peak >= MINERAL_CORE_CONTRAST) {
                specks.addAll(splitLargeSpeck(normalizedOre, speck, contrast, peak));
            }
        }
        if (specks.isEmpty()) {
            return candidates > 0 && !transparentOverlay
                    ? new OreSpeckAnalysis(List.of(), Source.PROCEDURAL, resolution, normalizedOre)
                    : empty(resolution);
        }
        return new OreSpeckAnalysis(specks, Source.HOST_PALETTE, resolution, null);
    }

    private static OreSpeckAnalysis fromSpecks(
            List<OreSpeck> specks, Source source, int resolution) {
        return specks.isEmpty()
                ? empty(resolution)
                : new OreSpeckAnalysis(specks, source, resolution, null);
    }

    /** Picks the rock whose exact colors cover the most ore-texture pixels. */
    @Nullable
    public static ArgbImage pickHost(ArgbImage ore, List<ArgbImage> candidates) {
        return pickHost(ore, candidates, GRID);
    }

    @Nullable
    public static ArgbImage pickHost(
            ArgbImage ore, Iterable<ArgbImage> candidates, int resolution) {
        int[] orePixels = ore.normalized(resolution).pixels();
        int opaque = 0;
        for (int color : orePixels) {
            if (ArgbImage.alpha(color) >= OPAQUE_ALPHA) {
                opaque++;
            }
        }

        ArgbImage best = null;
        int bestMatches = 0;
        int bestPositionMatches = 0;
        for (ArgbImage candidate : candidates) {
            Set<Integer> colors = opaqueColors(candidate);
            int[] hostPixels = candidate.normalized(resolution).pixels();
            int paletteMatches = 0;
            int positionMatches = 0;
            int nearbyPositions = 0;
            for (int index = 0; index < orePixels.length; index++) {
                int oreColor = orePixels[index];
                if (ArgbImage.alpha(oreColor) < OPAQUE_ALPHA) {
                    continue;
                }
                if (colors.contains(oreColor & 0xFFFFFF)) {
                    paletteMatches++;
                }
                int hostColor = hostPixels[index];
                if (closeColor(oreColor, hostColor)) {
                    nearbyPositions++;
                    if ((hostColor & 0xFFFFFF) == (oreColor & 0xFFFFFF)) {
                        positionMatches++;
                    }
                }
            }

            // Repainted backgrounds can share a palette even if they barely match by position.
            if (positionMatches < opaque * MINIMUM_POSITION_MATCH_SHARE
                    && paletteMatches < opaque * MINIMUM_PALETTE_MATCH_SHARE
                    && nearbyPositions < opaque * ALIGNED_HOST_SHARE) {
                continue;
            }
            int matches =
                    nearbyPositions >= opaque * ALIGNED_HOST_SHARE
                            ? Math.max(paletteMatches, nearbyPositions)
                            : paletteMatches;
            if (matches > bestMatches
                    || matches == bestMatches && positionMatches > bestPositionMatches) {
                best = candidate;
                bestMatches = matches;
                bestPositionMatches = positionMatches;
            }
        }
        return best;
    }

    private static boolean isAligned(int[] ore, int[] host) {
        int opaque = 0;
        int corresponding = 0;
        for (int index = 0; index < ore.length; index++) {
            if (ArgbImage.alpha(ore[index]) >= OPAQUE_ALPHA) {
                opaque++;
                if (closeColor(ore[index], host[index])) {
                    corresponding++;
                }
            }
        }
        return opaque > 0 && corresponding >= opaque * ALIGNED_HOST_SHARE;
    }

    private static boolean closeColor(int ore, int host) {
        return ArgbImage.alpha(host) >= OPAQUE_ALPHA
                && channelDifference(ore, host) <= POSITION_COLOR_TOLERANCE;
    }

    private static int peakContrast(
            OreSpeck speck, Set<Integer> hostColors, Map<Integer, Integer> contrast) {
        int peak = 0;
        for (int pixel = 0; pixel < speck.size(); pixel++) {
            int rgb = speck.pixelColor(pixel) & 0xFFFFFF;
            int distance =
                    contrast.computeIfAbsent(
                            rgb,
                            color ->
                                    hostColors.stream()
                                            .mapToInt(host -> channelDifference(color, host))
                                            .min()
                                            .orElse(0));
            peak = Math.max(peak, distance);
        }
        return peak;
    }

    /**
     * A shaded bridge can link several otherwise separate minerals. Find high contrast cores in
     * broad components, then assign the intervening pixels by distance within the mask.
     */
    private static List<OreSpeck> splitLargeSpeck(
            ArgbImage image, OreSpeck speck, Map<Integer, Integer> contrast, int peak) {
        int size = image.width();
        int areaScale = OreSpeckType.areaScale(size);
        if (Math.max(speck.width(), speck.height()) * 2 <= size || speck.size() < 16 * areaScale) {
            return List.of(speck);
        }

        int coreThreshold = Math.max(24, (int) Math.ceil(0.35D * peak));
        int[] labels = new int[size * size];
        boolean[] core = new boolean[labels.length];
        for (int pixel = 0; pixel < speck.size(); pixel++) {
            int index = sourceIndex(speck, pixel, size);
            labels[index] = -1;
            core[index] = contrast.get(speck.pixelColor(pixel) & 0xFFFFFF) >= coreThreshold;
        }
        List<OreSpeck> markers =
                connectedSpecks(image, core, false).stream()
                        .filter(marker -> marker.size() >= 2 * areaScale)
                        .toList();
        if (markers.size() < 2) {
            return List.of(speck);
        }

        List<List<Integer>> fragments = new ArrayList<>(markers.size());
        Deque<Integer> frontier = new ArrayDeque<>();
        for (int label = 0; label < markers.size(); label++) {
            OreSpeck marker = markers.get(label);
            List<Integer> fragment = new ArrayList<>();
            fragments.add(fragment);
            for (int pixel = 0; pixel < marker.size(); pixel++) {
                int index = sourceIndex(marker, pixel, size);
                labels[index] = label + 1;
                fragment.add(index);
                frontier.addLast(index);
            }
        }
        while (!frontier.isEmpty()) {
            int index = frontier.removeFirst();
            int label = labels[index];
            int x = index % size;
            int y = index / size;
            for (int ny = Math.max(0, y - 1); ny <= Math.min(size - 1, y + 1); ny++) {
                for (int nx = Math.max(0, x - 1); nx <= Math.min(size - 1, x + 1); nx++) {
                    int neighbor = ny * size + nx;
                    if (labels[neighbor] == -1) {
                        labels[neighbor] = label;
                        fragments.get(label - 1).add(neighbor);
                        frontier.addLast(neighbor);
                    }
                }
            }
        }
        return fragments.stream().map(fragment -> createSpeck(image, fragment)).toList();
    }

    private static int sourceIndex(OreSpeck speck, int pixel, int size) {
        return (speck.originY() + speck.pixelY(pixel)) * size
                + speck.originX()
                + speck.pixelX(pixel);
    }

    private static int channelDifference(int first, int second) {
        return Math.max(
                Math.abs(ArgbImage.red(first) - ArgbImage.red(second)),
                Math.max(
                        Math.abs(ArgbImage.green(first) - ArgbImage.green(second)),
                        Math.abs(ArgbImage.blue(first) - ArgbImage.blue(second))));
    }

    /** Reads the full palette of the first frame, including shades lost by downsampling. */
    private static Set<Integer> opaqueColors(ArgbImage image) {
        int frameSize = Math.min(image.width(), image.height());
        Set<Integer> colors = new HashSet<>();
        for (int y = 0; y < frameSize; y++) {
            for (int x = 0; x < frameSize; x++) {
                int color = image.get(x, y);
                if (ArgbImage.alpha(color) >= OPAQUE_ALPHA) {
                    colors.add(color & 0xFFFFFF);
                }
            }
        }
        return colors;
    }

    /**
     * Groups mask pixels into 8-connected fragments, ordered by their position on the source
     * texture.
     */
    static List<OreSpeck> connectedSpecks(ArgbImage image, boolean[] mask) {
        return connectedSpecks(image, mask, true);
    }

    private static List<OreSpeck> connectedSpecks(
            ArgbImage image, boolean[] mask, boolean diagonal) {
        int width = image.width();
        int height = image.height();
        boolean[] visited = new boolean[mask.length];
        List<OreSpeck> specks = new ArrayList<>();
        Deque<Integer> queue = new ArrayDeque<>();
        for (int start = 0; start < mask.length; start++) {
            if (!mask[start] || visited[start]) {
                continue;
            }

            List<Integer> component = new ArrayList<>();
            visited[start] = true;
            queue.add(start);
            while (!queue.isEmpty()) {
                int index = queue.poll();
                component.add(index);
                int x = index % width;
                int y = index / width;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx;
                        int ny = y + dy;
                        if ((dx == 0 && dy == 0)
                                || (!diagonal && dx != 0 && dy != 0)
                                || nx < 0
                                || ny < 0
                                || nx >= width
                                || ny >= height) {
                            continue;
                        }
                        int neighbor = ny * width + nx;
                        if (mask[neighbor] && !visited[neighbor]) {
                            visited[neighbor] = true;
                            queue.add(neighbor);
                        }
                    }
                }
            }

            specks.add(createSpeck(image, component));
        }
        return specks;
    }

    private static OreSpeck createSpeck(ArgbImage image, List<Integer> component) {
        int width = image.width();
        int[] xs = new int[component.size()];
        int[] ys = new int[component.size()];
        int[] colors = new int[component.size()];
        for (int pixel = 0; pixel < component.size(); pixel++) {
            int index = component.get(pixel);
            xs[pixel] = index % width;
            ys[pixel] = index / width;
            colors[pixel] = image.pixels()[index];
        }
        return OreSpeck.fromAbsolutePixels(xs, ys, colors, width);
    }

    /** All specks of the original texture, ordered by position; this count is the "normal" fill. */
    public List<OreSpeck> specks() {
        return specks;
    }

    public int total() {
        return specks.size();
    }

    public int count(OreSpeckType type) {
        return countsByType[type.ordinal()];
    }

    public List<OreSpeck> specksOf(OreSpeckType type) {
        return specks.stream().filter(speck -> speck.type() == type).toList();
    }

    /** Speck size (pixels) to number of specks of that size. */
    public SortedMap<Integer, Integer> sizeHistogram() {
        return sizeHistogram;
    }

    public int totalPixels() {
        int total = 0;
        for (OreSpeck speck : specks) {
            total += speck.size();
        }
        return total;
    }

    /**
     * Side of the square grid the specks were read on; layouts are generated at the same
     * resolution.
     */
    public int resolution() {
        return resolution;
    }

    public Source source() {
        return source;
    }

    @Nullable
    ArgbImage proceduralTexture() {
        return proceduralTexture;
    }

    public String summary() {
        return total()
                + " specks (type1="
                + count(OreSpeckType.TYPE_1)
                + ", type2="
                + count(OreSpeckType.TYPE_2)
                + ", type3="
                + count(OreSpeckType.TYPE_3)
                + ", type4="
                + count(OreSpeckType.TYPE_4)
                + ", sizes="
                + sizeHistogram
                + ", source="
                + source
                + ", resolution="
                + resolution
                + ")";
    }

    public enum Source {
        /** Opaque pixels of a separate ore overlay texture. */
        OVERLAY,
        /** Opaque colors absent from the source rock's palette. */
        HOST_PALETTE,
        /** Solid ore surface with no matching rock colors. */
        PROCEDURAL,
        NONE
    }
}
