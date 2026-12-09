package dev.client.ore.speck;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Quilts overlapping samples using minimum-error seams. Every output pixel comes directly from the
 * source image, without rotations, interpolation or new colors.
 */
final class OreTextureSynthesis {
    private OreTextureSynthesis() {}

    static ArgbImage synthesize(ArgbImage source, long seed) {
        int size = source.width();
        if (size != source.height() || size < 8 || hasFrameOrTransparency(source)) {
            return source;
        }

        Random random = new Random(seed);
        if (hasNestedPattern(source)) {
            return reshapePattern(source, random);
        }
        int patch = Math.max(4, (int) Math.round(size * (0.375D + random.nextDouble() * 0.1875D)));
        int overlap = Math.max(2, patch / 3);
        int step = patch - overlap;
        int[] output = new int[size * size];
        boolean[] filled = new boolean[output.length];
        for (int y = 0; y < size; y += step) {
            for (int x = 0; x < size; x += step) {
                int width = Math.min(patch, size - x);
                int height = Math.min(patch, size - y);
                if (width <= overlap && x > 0 || height <= overlap && y > 0) {
                    continue;
                }
                Candidate sample = choose(source, output, filled, x, y, width, height, random);
                paste(source, output, filled, sample, x, y, width, height, overlap);
            }
        }
        for (boolean pixel : filled) {
            if (!pixel) {
                return source;
            }
        }
        return acceptable(source.pixels(), output, size)
                ? new ArgbImage(size, size, output)
                : source;
    }

    private static Candidate choose(
            ArgbImage source,
            int[] output,
            boolean[] filled,
            int x,
            int y,
            int width,
            int height,
            Random random) {
        int size = source.width();
        List<Candidate> samples = new ArrayList<>();
        long minimum = Long.MAX_VALUE;
        for (int sy = 0; sy <= size - height; sy++) {
            for (int sx = 0; sx <= size - width; sx++) {
                long error = 0;
                for (int py = 0; py < height; py++) {
                    for (int px = 0; px < width; px++) {
                        int target = (y + py) * size + x + px;
                        if (filled[target]) {
                            error += difference(output[target], source.get(sx + px, sy + py));
                        }
                    }
                }
                if (error < minimum) {
                    minimum = error;
                }
                samples.add(new Candidate(sx, sy, error));
            }
        }
        // A single exact winner repeatedly copies the same source continuation. Allow a small
        // error band, then let the minimum-cost seam choose where neighboring structures join.
        long threshold = minimum + Math.max(1L, minimum / 10L);
        List<Candidate> best =
                samples.stream().filter(sample -> sample.error() <= threshold).toList();
        return best.get(random.nextInt(best.size()));
    }

    private static void paste(
            ArgbImage source,
            int[] output,
            boolean[] filled,
            Candidate sample,
            int x,
            int y,
            int width,
            int height,
            int overlap) {
        int size = source.width();
        int left = x == 0 ? 0 : Math.min(overlap, width);
        int top = y == 0 ? 0 : Math.min(overlap, height);
        int[] vertical =
                left == 0
                        ? new int[height]
                        : seam(source, output, sample, x, y, left, height, false);
        int[] horizontal =
                top == 0 ? new int[width] : seam(source, output, sample, x, y, width, top, true);
        for (int py = 0; py < height; py++) {
            for (int px = 0; px < width; px++) {
                int index = (y + py) * size + x + px;
                boolean keepLeft = px < left && px < vertical[py];
                boolean keepTop = py < top && py < horizontal[px];
                if (!filled[index] || !(keepLeft || keepTop)) {
                    output[index] = source.get(sample.x() + px, sample.y() + py);
                    filled[index] = true;
                }
            }
        }
    }

    /** Dynamic programming finds a minimum-cost path through an overlapping strip. */
    private static int[] seam(
            ArgbImage source,
            int[] output,
            Candidate sample,
            int x,
            int y,
            int width,
            int height,
            boolean horizontal) {
        int steps = horizontal ? width : height;
        int choices = horizontal ? height : width;
        long[][] costs = new long[steps][choices];
        int[][] previous = new int[steps][choices];
        for (int step = 0; step < steps; step++) {
            for (int choice = 0; choice < choices; choice++) {
                int px = horizontal ? step : choice;
                int py = horizontal ? choice : step;
                long error =
                        difference(
                                output[(y + py) * source.width() + x + px],
                                source.get(sample.x() + px, sample.y() + py));
                if (step > 0) {
                    int best = choice;
                    for (int candidate = Math.max(0, choice - 1);
                            candidate <= Math.min(choices - 1, choice + 1);
                            candidate++) {
                        if (costs[step - 1][candidate] < costs[step - 1][best]) {
                            best = candidate;
                        }
                    }
                    previous[step][choice] = best;
                    error += costs[step - 1][best];
                }
                costs[step][choice] = error;
            }
        }
        int[] result = new int[steps];
        int best = 0;
        for (int choice = 1; choice < choices; choice++) {
            if (costs[steps - 1][choice] < costs[steps - 1][best]) {
                best = choice;
            }
        }
        for (int step = steps - 1; step >= 0; step--) {
            result[step] = best;
            best = previous[step][best];
        }
        return result;
    }

    private static long difference(int a, int b) {
        int red = ArgbImage.red(a) - ArgbImage.red(b);
        int green = ArgbImage.green(a) - ArgbImage.green(b);
        int blue = ArgbImage.blue(a) - ArgbImage.blue(b);
        return 2L * red * red + 4L * green * green + blue * blue;
    }

    /**
     * Nested contours have gradients pointing away from one shared center. Quilting their parts
     * would create competing centers, so preserve the entire motif when this evidence is strong.
     */
    private static boolean hasNestedPattern(ArgbImage source) {
        int size = source.width();
        double center = (size - 1) / 2.0D;
        long aligned = 0;
        long total = 0;
        for (int y = 1; y < size - 1; y++) {
            for (int x = 1; x < size - 1; x++) {
                int pixel = source.get(x, y);
                long horizontal = difference(pixel, source.get(x + 1, y));
                long vertical = difference(pixel, source.get(x, y + 1));
                total += horizontal + vertical;
                aligned += Math.abs(x - center) > Math.abs(y - center) ? horizontal : vertical;
            }
        }
        return total > 0 && aligned > total * 0.72D;
    }

    private static ArgbImage reshapePattern(ArgbImage source, Random random) {
        int size = source.width();
        int[] xs = monotoneCoordinates(size, random);
        int[] ys = monotoneCoordinates(size, random);
        int[] pixels = new int[size * size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                pixels[y * size + x] = source.get(xs[x], ys[y]);
            }
        }
        return acceptable(source.pixels(), pixels, size)
                ? new ArgbImage(size, size, pixels)
                : source;
    }

    private static int[] monotoneCoordinates(int size, Random random) {
        double[] widths = new double[4];
        double total = 0;
        for (int segment = 0; segment < widths.length; segment++) {
            widths[segment] = 0.7D + random.nextDouble() * 0.6D;
            total += widths[segment];
        }
        int[] coordinates = new int[size];
        double previous = 0;
        for (int segment = 0; segment < widths.length; segment++) {
            int start = segment * (size - 1) / widths.length;
            int end = (segment + 1) * (size - 1) / widths.length;
            double next = previous + widths[segment] / total * (size - 1);
            for (int position = start; position <= end; position++) {
                double progress = (position - start) / (double) (end - start);
                coordinates[position] =
                        Math.min(
                                size - 1,
                                (int) Math.round(previous + (next - previous) * progress));
            }
            previous = next;
        }
        return coordinates;
    }

    private static boolean hasFrameOrTransparency(ArgbImage source) {
        int size = source.width();
        long edge = 0;
        long inner = 0;
        int innerCount = 0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int pixel = source.get(x, y);
                if (ArgbImage.alpha(pixel) != 255) {
                    return true;
                }
                if (x + 1 < size && y > 0 && y < size - 1) {
                    long gradient = difference(pixel, source.get(x + 1, y));
                    if (x == 0 || x == size - 2) {
                        edge += gradient;
                    } else {
                        inner += gradient;
                        innerCount++;
                    }
                }
                if (y + 1 < size && x > 0 && x < size - 1) {
                    long gradient = difference(pixel, source.get(x, y + 1));
                    if (y == 0 || y == size - 2) {
                        edge += gradient;
                    } else {
                        inner += gradient;
                        innerCount++;
                    }
                }
            }
        }
        int edgeCount = 4 * (size - 2);
        return edge * innerCount > inner * edgeCount * 3L;
    }

    private static boolean acceptable(int[] original, int[] result, int size) {
        Map<Integer, Integer> counts = new HashMap<>();
        int changed = 0;
        long originalEdges = 0;
        long resultEdges = 0;
        for (int index = 0; index < original.length; index++) {
            counts.merge(original[index], 1, Integer::sum);
            counts.merge(result[index], -1, Integer::sum);
            if (original[index] != result[index]) {
                changed++;
            }
            if (index % size != 0) {
                originalEdges += difference(original[index], original[index - 1]);
                resultEdges += difference(result[index], result[index - 1]);
            }
            if (index >= size) {
                originalEdges += difference(original[index], original[index - size]);
                resultEdges += difference(result[index], result[index - size]);
            }
        }
        int difference = counts.values().stream().mapToInt(Math::abs).sum();
        return changed >= original.length / 16
                && difference <= original.length / 2
                && resultEdges <= originalEdges * 3 / 2 + size * size * 100L;
    }

    private record Candidate(int x, int y, long error) {}
}
