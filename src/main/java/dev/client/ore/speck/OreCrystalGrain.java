package dev.client.ore.speck;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Random;

/** Rebuilds the grain of a solid material without copying whole pixel rows or adding colors. */
final class OreCrystalGrain {
    private OreCrystalGrain() {}

    static ArgbImage rebuild(
            ArgbImage source, long seed, int variant, OreTextureSynthesis.Motif motif) {
        int n = source.width();
        int family = Math.floorMod(variant, 12);
        Random random = new Random(seed);
        double aim = random.nextDouble();
        double direction = motif.direction();
        boolean layered = Double.isFinite(direction);
        double angle = layered ? direction + (aim - 0.5D) * 1.25D : aim * 2.0D * Math.PI;
        int count =
                switch (family % 4) {
                    case 0 -> 5;
                    case 1 -> 9;
                    case 2 -> 7;
                    default -> 13;
                };
        Crust[] fragments = new Crust[count];
        for (int i = 0; i < count; i++) {
            double orbit = i * 2.0D * Math.PI / count + (random.nextDouble() - 0.5D) * 0.64D;
            double radius = 0.20D + random.nextDouble() * 0.36D;
            double x =
                    switch (family / 4) {
                        case 0 -> random.nextDouble();
                        case 1 -> 0.5D + radius * Math.cos(orbit + angle);
                        default -> (i + 0.5D) / count;
                    };
            double y =
                    switch (family / 4) {
                        case 0 -> random.nextDouble();
                        case 1 -> 0.5D + radius * Math.sin(orbit + angle);
                        default -> 0.16D + 0.68D * random.nextDouble();
                    };
            double jitter = layered ? 1.65D : family % 4 == 2 ? 1.15D : 4.5D;
            double bearing = angle + (random.nextDouble() - 0.5D) * jitter;
            fragments[i] =
                    new Crust(
                            x,
                            y,
                            Math.cos(bearing),
                            Math.sin(bearing),
                            random.nextDouble(),
                            0.95D
                                    + random.nextDouble() * (family % 4 == 2 ? 1.7D : 0.85D)
                                    + (layered ? 0.55D : 0.0D));
        }

        // Luminance ranking uses the original histogram. Coherent clay-like plates and splinters
        // take whole tonal ranges while each pixel still comes from the user's current texture
        // pack.
        Integer[] palette =
                Arrays.stream(source.pixels())
                        .filter(pixel -> ArgbImage.alpha(pixel) == 255)
                        .boxed()
                        .sorted(
                                Comparator.comparingInt(OreCrystalGrain::light)
                                        .thenComparingInt(Integer::intValue))
                        .toArray(Integer[]::new);
        Shade[] samples = new Shade[palette.length];
        int sampleCount = 0;
        long contourSeed = seed ^ (0xA8EF77B3C13595E5L * (family + 1));
        Contours contours = Contours.of(source, contourSeed);
        BrokenRings rings =
                motif.rings() ? BrokenRings.of(contourSeed ^ 0xEF35A78C194C37CBL) : null;
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int index = y * n + x;
                if (ArgbImage.alpha(source.pixels()[index]) == 0) continue;
                double px = (x + 0.5D) / n;
                double py = (y + 0.5D) / n;
                double wx = px + 0.052D * Math.sin(py * 12.0D + angle);
                double wy = py + 0.047D * Math.sin(px * 15.0D - angle);
                double closest = Double.POSITIVE_INFINITY;
                double second = closest;
                double shade = 0;
                for (Crust f : fragments) {
                    double dx = wx - f.x();
                    double dy = wy - f.y();
                    double u = dx * f.cos() + dy * f.sin();
                    double v = -dx * f.sin() + dy * f.cos();
                    double d = u * u / f.stretch() + v * v * f.stretch();
                    if (d < closest) {
                        second = closest;
                        closest = d;
                        shade = f.tint() * 0.49D + u * 0.77D - v * 0.28D;
                    } else if (d < second) {
                        second = d;
                    }
                }
                double fine = random.nextDouble() - 0.5D;
                double edge = Math.min(Math.min(px, 1.0D - px), Math.min(py, 1.0D - py));
                double facet = Math.min(1.0D, (second - closest) * 22.0D);
                double texture =
                        switch (family % 4) {
                            case 0 -> shade + 0.23D * facet - 0.95D * closest;
                            case 1 -> shade - 0.22D * facet + 0.35D * closest;
                            case 2 ->
                                    shade
                                            + 0.15D
                                                    * Math.sin(
                                                            (wx * Math.cos(angle)
                                                                            + wy * Math.sin(angle))
                                                                    * 27.0D);
                            default -> shade + 0.10D * facet + 0.12D * Math.sin((wx - wy) * 21.0D);
                        };
                double t = Math.clamp((edge - 0.065D) / 0.145D, 0.0D, 1.0D);
                double interior = t * t * (3.0D - 2.0D * t);
                double contour = contours.sample(px, py) * motif.strength();
                if (rings != null) contour += rings.highlight(px, py);
                contour *= interior;
                samples[sampleCount++] =
                        new Shade(
                                index,
                                texture
                                        + contour
                                        + 0.10D * fine
                                        - Math.max(0.0D, 0.20D - edge) * 1.1D);
            }
        }
        Arrays.sort(
                samples, Comparator.comparingDouble(Shade::value).thenComparingInt(Shade::index));
        int[] pixels = new int[source.pixels().length];
        for (int rank = 0; rank < samples.length; rank++)
            pixels[samples[rank].index()] = palette[rank];
        return removeStraightRim(new ArgbImage(n, n, pixels), seed);
    }

    /**
     * Sample a gently shifted and folded version of the original luminance motif. Sampling only
     * informs ranking; the colors themselves still come from the exact source histogram.
     */
    private record Contours(
            ArgbImage source,
            double center,
            double range,
            double shear,
            double shiftX,
            double shiftY,
            double phaseX,
            double phaseY) {
        static Contours of(ArgbImage source, long seed) {
            Random random = new Random(seed);
            int min = 255;
            int max = 0;
            for (int color : source.pixels()) {
                if (ArgbImage.alpha(color) == 0) continue;
                int value = light(color);
                min = Math.min(min, value);
                max = Math.max(max, value);
            }
            return new Contours(
                    source,
                    (min + max) * 0.5D,
                    Math.max(30, max - min),
                    (random.nextDouble() - 0.5D) * 0.25D,
                    (random.nextDouble() - 0.5D) * 0.13D,
                    (random.nextDouble() - 0.5D) * 0.13D,
                    random.nextDouble() * 6.28318530718D,
                    random.nextDouble() * 6.28318530718D);
        }

        double sample(double x, double y) {
            int n = source.width();
            double sx = x + shiftX + shear * (y - 0.5D) + 0.025D * Math.sin(y * 11.0D + phaseX);
            double sy = y + shiftY - shear * (x - 0.5D) + 0.025D * Math.sin(x * 13.0D + phaseY);
            double u = Math.clamp(sx * n - 0.5D, 0.0D, n - 1.0D);
            double v = Math.clamp(sy * n - 0.5D, 0.0D, n - 1.0D);
            int ix = Math.min(n - 2, (int) u);
            int iy = Math.min(n - 2, (int) v);
            double dx = u - ix;
            double dy = v - iy;
            double first = tone(ix, iy) * (1.0D - dx) + tone(ix + 1, iy) * dx;
            double second = tone(ix, iy + 1) * (1.0D - dx) + tone(ix + 1, iy + 1) * dx;
            return (first * (1.0D - dy) + second * dy - center) / range;
        }

        private double tone(int x, int y) {
            int color = source.get(x, y);
            return ArgbImage.alpha(color) == 0 ? center : light(color);
        }
    }

    /** Two chipped, slightly stepped arcs suggest the original cross-section, not a rim frame. */
    private record BrokenRings(
            double x, double y, double cos, double sin, double phase, double inner, double outer) {
        static BrokenRings of(long seed) {
            Random random = new Random(seed);
            double bend = (random.nextDouble() - 0.5D) * 0.48D;
            return new BrokenRings(
                    0.42D + random.nextDouble() * 0.16D,
                    0.42D + random.nextDouble() * 0.16D,
                    Math.cos(bend),
                    Math.sin(bend),
                    random.nextDouble() * 2.0D * Math.PI,
                    0.145D + 0.045D * random.nextDouble(),
                    0.302D + 0.055D * random.nextDouble());
        }

        double highlight(double px, double py) {
            double dx = px - x;
            double dy = py - y;
            double u = dx * cos + dy * sin;
            double v = -dx * sin + dy * cos;
            double theta = Math.atan2(v, u);
            double ridge =
                    Math.max(Math.abs(u), Math.abs(v)) * 0.88D
                            + Math.hypot(u, v) * 0.12D
                            + 0.015D * Math.sin(theta * 3.0D + phase);
            double a = 0.83D * arc(ridge, inner, theta - phase);
            double b = 0.93D * arc(ridge, outer, theta - phase + 1.65D);
            return Math.max(a, b);
        }

        private static double arc(double radius, double band, double angle) {
            // Different interrupted sectors in the two bands keep the motif from looking stamped.
            double chipped =
                    Math.clamp(
                            (0.55D + Math.cos(angle) + 0.22D * Math.sin(3.0D * angle)) * 2.8D,
                            0.0D,
                            1.0D);
            double distance = Math.abs(radius - band);
            return Math.max(0.0D, 1.0D - distance / 0.049D) * chipped;
        }
    }

    /**
     * Break bright straight seams in the outer lanes without recoloring the tile. The chosen bright
     * pixel is exchanged with a darker one inside the tile, near a matching highlight. Each
     * exchange decreases the number of bright rim pixels, so fixes cannot reintroduce artifacts in
     * a perpendicular edge or loop indefinitely.
     */
    static ArgbImage removeStraightRim(ArgbImage image, long seed) {
        int size = image.width();
        int[] source = image.pixels();
        int threshold = brightThreshold(source);
        int highlights = 0;
        int opaque = 0;
        for (int color : source) {
            if (ArgbImage.alpha(color) == 0) continue;
            opaque++;
            if (light(color) >= threshold) highlights++;
        }
        // In almost uniformly light textures the light shade is a background, not a streak.
        if (highlights * 3 > opaque * 2) return image;
        int[] pixels = source.clone();
        int border = Math.max(1, size / 8);
        int maxRun = Math.max(2, 3 * size / 16);
        boolean changed = false;
        for (int axis = 0; axis < 2; axis++) {
            for (int edge = 0; edge < 2; edge++) {
                for (int depth = 0; depth < border; depth++) {
                    int lane = edge == 0 ? depth : size - depth - 1;
                    int run = 0;
                    for (int k = 0; k < size; k++) {
                        int index = axis == 0 ? lane * size + k : k * size + lane;
                        if (ArgbImage.alpha(pixels[index]) == 0
                                || light(pixels[index]) < threshold) {
                            run = 0;
                        } else if (++run > maxRun) {
                            int cut = k - 1 - (int) ((seed >>> ((k + lane) & 31)) & 1);
                            int rim = axis == 0 ? lane * size + cut : cut * size + lane;
                            int inner = replacement(pixels, rim, size, border, threshold);
                            if (inner < 0) break;
                            int color = pixels[rim];
                            pixels[rim] = pixels[inner];
                            pixels[inner] = color;
                            run = k - cut;
                            changed = true;
                        }
                    }
                }
            }
        }
        return changed ? new ArgbImage(size, size, pixels) : image;
    }

    private static int replacement(int[] pixels, int rim, int size, int border, int threshold) {
        int best = -1;
        double score = Double.POSITIVE_INFINITY;
        int rx = rim % size;
        int ry = rim / size;
        for (int y = border; y < size - border; y++) {
            for (int x = border; x < size - border; x++) {
                int index = y * size + x;
                int shade = light(pixels[index]);
                if (ArgbImage.alpha(pixels[index]) == 0 || shade >= threshold) continue;
                int companions = 0;
                if (light(pixels[index - 1]) >= threshold) companions++;
                if (light(pixels[index + 1]) >= threshold) companions++;
                if (light(pixels[index - size]) >= threshold) companions++;
                if (light(pixels[index + size]) >= threshold) companions++;
                double cost =
                        Math.abs(x - rx)
                                + Math.abs(y - ry)
                                + (threshold - shade) * 0.035D
                                + Math.abs(companions - 2) * 1.45D;
                if (cost < score) {
                    score = cost;
                    best = index;
                }
            }
        }
        return best;
    }

    static int brightThreshold(int[] pixels) {
        int darkest = 255;
        int brightest = 0;
        for (int color : pixels) {
            if (ArgbImage.alpha(color) == 0) continue;
            int light = light(color);
            darkest = Math.min(darkest, light);
            brightest = Math.max(brightest, light);
        }
        return brightest - darkest < 22
                ? 256
                : darkest + (int) Math.ceil((brightest - darkest) * 0.64D);
    }

    static int light(int pixel) {
        return (54 * ArgbImage.red(pixel)
                        + 183 * ArgbImage.green(pixel)
                        + 19 * ArgbImage.blue(pixel)
                        + 128)
                >> 8;
    }

    private record Crust(double x, double y, double cos, double sin, double tint, double stretch) {}

    private record Shade(int index, double value) {}
}
