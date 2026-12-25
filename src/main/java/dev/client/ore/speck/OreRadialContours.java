package dev.client.ore.speck;

import java.util.Arrays;
import java.util.Random;

/** Protects the source's nested pixel contours without recreating a tile-shaped rim. */
final class OreRadialContours {
    private OreRadialContours() {}

    static ArgbImage transfer(
            ArgbImage original, ArgbImage field, long seed, int columns, int rows) {
        Random random = new Random(seed ^ 0x2545F4914F6CDD1DL);
        Anchor[] anchors = new Anchor[columns * rows];
        int[] palette = Arrays.stream(original.pixels()).distinct().toArray();
        for (int i = 0; i < anchors.length; i++) {
            double turn = random.nextDouble(-.32, .32);
            anchors[i] =
                    new Anchor(
                            random.nextDouble(.20, .80),
                            random.nextDouble(.20, .80),
                            random.nextDouble(.65, .83),
                            random.nextDouble(.62, .83),
                            Math.cos(turn),
                            Math.sin(turn),
                            random.nextBoolean(),
                            random.nextDouble(0, 2 * Math.PI));
        }
        int width = field.width(), height = field.height();
        int[] result = field.pixels().clone();
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                double u = (double) x * columns / width, v = (double) y * rows / height;
                int ix = (int) Math.floor(u), iy = (int) Math.floor(v);
                double best = Double.POSITIVE_INFINITY;
                double sourceU = 0, sourceV = 0;
                for (int cy = iy - 1; cy <= iy + 1; cy++)
                    for (int cx = ix - 1; cx <= ix + 1; cx++) {
                        Anchor a =
                                anchors[
                                        Math.floorMod(cy, rows) * columns
                                                + Math.floorMod(cx, columns)];
                        double xx = u - cx - a.x(), yy = v - cy - a.y();
                        double px = (xx * a.cos() + yy * a.sin()) / a.rx();
                        double py = (yy * a.cos() - xx * a.sin()) / a.ry();
                        double distance =
                                .82 * Math.max(Math.abs(px), Math.abs(py))
                                        + .18 * Math.hypot(px, py);
                        if (distance < best) {
                            best = distance;
                            double warpedX = px + .055 * Math.sin(py * 7.3 + a.phase());
                            double warpedY = py + .065 * Math.sin(px * 6.7 - a.phase());
                            sourceU = a.flip() ? -warpedX : warpedX;
                            sourceV = warpedY;
                        }
                    }
                if (best >= .89) continue;
                // Keep the two inner contours. The source rim lies outside the patch and must not
                // bridge two neighboring motifs into a tall or wide rectangular stripe.
                int sample =
                        original.get(
                                sourceIndex(sourceU, original.width()),
                                sourceIndex(sourceV, original.height()));
                int at = y * width + x;
                double t = Math.clamp((.89 - best) / .26, 0, 1);
                result[at] =
                        t == 1
                                ? sample
                                : nearestPalette(result[at], sample, t * t * (3 - 2 * t), palette);
            }
        return trimParallelRuns(original, new ArgbImage(width, height, result));
    }

    /** Thin only long bands that occupy at least two parallel texel rows. */
    static ArgbImage trimParallelRuns(ArgbImage original, ArgbImage field) {
        Integer[] palette =
                Arrays.stream(original.pixels())
                        .boxed()
                        .sorted(java.util.Comparator.comparingInt(OreRadialContours::light))
                        .toArray(Integer[]::new);
        int dark = light(palette[palette.length / 4]);
        int bright = light(palette[4 * palette.length / 5]);
        int mid = palette[palette.length / 2];
        if (light(mid) <= dark || light(mid) >= bright) return field;
        int width = field.width(), height = field.height();
        int[] pixels = field.pixels();
        byte[] soften = new byte[pixels.length];
        int step = Math.max(1, original.width() / 16);
        int limit = 5 * step;
        for (boolean vertical : new boolean[] {false, true}) {
            int across = vertical ? width : height, along = vertical ? height : width;
            for (int line = 0; line < across; line++) {
                int next = (line + step) % across;
                for (int direction : new int[] {-1, 1}) {
                    int start = 0;
                    while (start < along
                            && inBand(
                                    pixels, vertical, width, line, next, start, direction, dark,
                                    bright)) start++;
                    int run = 0;
                    for (int j = 1; j <= along + 1; j++) {
                        int at = (start + j) % along;
                        boolean band =
                                j <= along
                                        && inBand(
                                                pixels, vertical, width, line, next, at, direction,
                                                dark, bright);
                        if (band) {
                            run++;
                        } else {
                            if (run > limit) {
                                // Keep one stroke, remove the extra width. Mark both ends less
                                // aggressively to retain the little hooks that identify the ring.
                                int end = j - 1;
                                int chosen = ((line + start + end) / step & 1) == 0 ? line : next;
                                for (int k = j - run + step; k < j - step; k++) {
                                    int pos = (start + k) % along;
                                    soften[index(vertical, width, chosen, pos)] = (byte) direction;
                                }
                            }
                            run = 0;
                        }
                    }
                }
            }
        }
        int[] trimmed = pixels.clone();
        int lighterDark = mid, darkerBright = mid;
        for (int color : palette) {
            if (light(color) > dark) {
                lighterDark = color;
                break;
            }
        }
        for (int i = palette.length - 1; i >= 0; i--) {
            if (light(palette[i]) < bright) {
                darkerBright = palette[i];
                break;
            }
        }
        for (int i = 0; i < pixels.length; i++) {
            if (soften[i] < 0) trimmed[i] = lighterDark;
            if (soften[i] > 0) trimmed[i] = darkerBright;
        }
        return new ArgbImage(width, height, trimmed);
    }

    private static boolean inBand(
            int[] pixels,
            boolean vertical,
            int width,
            int a,
            int b,
            int pos,
            int direction,
            int dark,
            int bright) {
        int u = light(pixels[index(vertical, width, a, pos)]),
                v = light(pixels[index(vertical, width, b, pos)]);
        return direction < 0 ? u <= dark && v <= dark : u >= bright && v >= bright;
    }

    private static int index(boolean vertical, int width, int across, int along) {
        return vertical ? along * width + across : across * width + along;
    }

    private static int light(int pixel) {
        return (54 * ArgbImage.red(pixel)
                        + 183 * ArgbImage.green(pixel)
                        + 19 * ArgbImage.blue(pixel))
                >> 8;
    }

    private static int sourceIndex(double coordinate, int size) {
        return Math.clamp((int) Math.floor((.5 + coordinate * .43) * size), 0, size - 1);
    }

    private static int nearestPalette(int background, int sample, double weight, int[] palette) {
        double r = blend(ArgbImage.red(background), ArgbImage.red(sample), weight);
        double g = blend(ArgbImage.green(background), ArgbImage.green(sample), weight);
        double b = blend(ArgbImage.blue(background), ArgbImage.blue(sample), weight);
        double best = Double.POSITIVE_INFINITY;
        int closest = background;
        for (int color : palette) {
            double dr = ArgbImage.red(color) - r,
                    dg = ArgbImage.green(color) - g,
                    db = ArgbImage.blue(color) - b;
            double dist = 2 * dr * dr + 4 * dg * dg + db * db;
            if (dist < best) {
                best = dist;
                closest = color;
            }
        }
        return closest;
    }

    private static double blend(int a, int b, double t) {
        return a + (b - a) * t;
    }

    private record Anchor(
            double x,
            double y,
            double rx,
            double ry,
            double cos,
            double sin,
            boolean flip,
            double phase) {}
}
