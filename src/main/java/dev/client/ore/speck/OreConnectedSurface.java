package dev.client.ore.speck;

import dev.world.level.levelgen.OreVisualStages;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** A toroidal face atlas: each of the twelve tiles shares its boundary with the next tile. */
final class OreConnectedSurface {
    static final int COLUMNS = 4;
    static final int ROWS = 3;
    static final int TILES = COLUMNS * ROWS;
    private static final double[] FILL = {0.05, 0.09, 0.15, 0.23, 0.33, 0.45, 0.58, 0.72, 0.86, 1};

    private final ArgbImage grain;
    private final byte[] firstVisibleStage;

    private OreConnectedSurface(ArgbImage grain, byte[] firstVisibleStage) {
        this.grain = grain;
        this.firstVisibleStage = firstVisibleStage;
    }

    static boolean supports(ArgbImage source) {
        return source.width() == source.height()
                && source.width() >= 16
                && Arrays.stream(source.pixels()).allMatch(p -> ArgbImage.alpha(p) == 255);
    }

    static int variant(int u, int v, int plane, int salt) {
        // Phase varies between separate planes, never between neighboring faces on one plane.
        int phase = plane * 0x9E3779B9 + salt * 0x85EBCA6B;
        phase ^= phase >>> 16;
        return tile(u + (phase & 7), v + ((phase >>> 3) & 7));
    }

    static List<OreConnectedSurface> build(ArgbImage source, long seed) {
        int n = source.width();
        ArgbImage grain = OreContinuousGrain.build(source, seed, COLUMNS, ROWS);
        double[] phase =
                new Random(seed ^ 0x91E10DA5C79E7B1DL).doubles(8, 0, 2 * Math.PI).toArray();
        List<OreConnectedSurface> result = new ArrayList<>(TILES);
        for (int y = 0; y < ROWS; y++) {
            for (int x = 0; x < COLUMNS; x++) {
                result.add(buildTile(grain, phase, x, y, n));
            }
        }
        return result;
    }

    private static OreConnectedSurface buildTile(
            ArgbImage source, double[] phase, int tx, int ty, int n) {
        int[] pixels = new int[n * n];
        byte[] first = new byte[pixels.length];
        int[] edgeRanks = new int[pixels.length];
        Arrays.fill(first, (byte) (FILL.length - 1));
        Arrays.fill(edgeRanks, -1);

        // Only the n-2 non-corner pixels are ranked per shared edge. The rank ordering and the
        // thresholds are identical on both sides, even if the two interiors use different ranks.
        for (int side = 0; side < 4; side++) {
            Integer[] edge = new Integer[n - 2];
            for (int i = 1; i < n - 1; i++) {
                edge[i - 1] =
                        switch (side) {
                            case 0 -> i;
                            case 1 -> (n - 1) * n + i;
                            case 2 -> i * n;
                            default -> i * n + n - 1;
                        };
            }
            Arrays.sort(
                    edge, Comparator.comparingDouble(i -> sample(phase, tx, ty, i % n, i / n, n)));
            for (int rank = 0; rank < edge.length; rank++) {
                edgeRanks[edge[rank]] = rank;
                for (int s = 0; s < FILL.length; s++) {
                    if (rank < Math.round(edge.length * FILL[s])) {
                        first[edge[rank]] = (byte) s;
                        break;
                    }
                }
            }
        }
        for (int y : new int[] {0, n - 1})
            for (int x : new int[] {0, n - 1}) {
                double corner = 0.16 + 0.82 * sample(phase, tx, ty, x, y, n);
                for (int s = 0; s < FILL.length; s++) {
                    if (corner <= FILL[s]) {
                        first[y * n + x] = (byte) s;
                        break;
                    }
                }
            }

        double[] values = new double[pixels.length];
        Integer[] interior = new Integer[(n - 2) * (n - 2)];
        int at = 0;
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                int i = y * n + x;
                pixels[i] =
                        source.get(
                                (tx * (n - 1) + x) % source.width(),
                                (ty * (n - 1) + y) % source.height());
                if (x == 0 || y == 0 || x == n - 1 || y == n - 1) continue;
                double score = sample(phase, tx, ty, x, y, n);
                int dx = Math.min(x, n - 1 - x);
                int dy = Math.min(y, n - 1 - y);
                int nearest =
                        dx < dy
                                ? (y * n + (x < n / 2 ? 0 : n - 1))
                                : (x + (y < n / 2 ? 0 : n - 1) * n);
                double transition = Math.max(0, 1.0 - Math.min(dx, dy) / (n * 0.19));
                double edgeScore = (edgeRanks[nearest] + 0.5) / (n - 2);
                values[i] = lerp(score, edgeScore, transition * transition);
                interior[at++] = i;
            }
        Arrays.sort(interior, Comparator.comparingDouble(i -> values[i]));
        int visible = 0;
        for (int s = 0; s < FILL.length; s++) {
            int border = 0;
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++) {
                    if ((x == 0 || y == 0 || x == n - 1 || y == n - 1) && first[y * n + x] <= s)
                        border++;
                }
            int target = (int) Math.round(n * n * FILL[s]) - border;
            while (visible < target) first[interior[visible++]] = (byte) s;
        }
        return new OreConnectedSurface(new ArgbImage(n, n, pixels), first);
    }

    ArgbImage render(int s) {
        if (s == OreVisualStages.COUNT - 1) return grain;
        int[] pixels = new int[firstVisibleStage.length];
        for (int i = 0; i < pixels.length; i++) {
            if (firstVisibleStage[i] <= s) pixels[i] = grain.pixels()[i];
        }
        return new ArgbImage(grain.width(), grain.height(), pixels);
    }

    private static double sample(double[] p, int tx, int ty, int x, int y, int n) {
        // Evaluate both texels facing an edge at exactly the same coordinate, including wraparound.
        double px =
                (x == n - 1 ? (tx + 1) % COLUMNS : tx + x / (double) (n - 1))
                        * (2 * Math.PI / COLUMNS);
        double py =
                (y == n - 1 ? (ty + 1) % ROWS : ty + y / (double) (n - 1)) * (2 * Math.PI / ROWS);
        double wave =
                0.18 * Math.sin(2 * px + py + p[0])
                        + 0.135 * Math.sin(px - 2 * py + p[1])
                        + 0.085 * Math.sin(3 * px + 4 * py + p[2])
                        + 0.055 * Math.sin(7 * px - 4 * py + p[3])
                        + 0.035 * Math.sin(11 * px + 7 * py + p[4]);
        return 0.5 + wave;
    }

    private static double lerp(double a, double b, double t) {
        return a * (1 - t) + b * t;
    }

    private static int tile(int x, int y) {
        return Math.floorMod(y, ROWS) * COLUMNS + Math.floorMod(x, COLUMNS);
    }
}
