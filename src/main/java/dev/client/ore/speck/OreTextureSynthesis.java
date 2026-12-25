package dev.client.ore.speck;

/**
 * Builds stable faceted variants of an opaque solid ore from its active resource-pack palette.
 * Alpha art and intentionally framed textures are not procedurally rearranged.
 */
final class OreTextureSynthesis {
    private OreTextureSynthesis() {}

    static ArgbImage synthesize(ArgbImage source, long seed) {
        return synthesize(source, seed, (int) seed);
    }

    static ArgbImage synthesize(ArgbImage source, long seed, int variant) {
        int size = source.width();
        if (size != source.height() || size < 8 || hasFrameOrTransparency(source)) {
            return source;
        }
        // The source's contours bias the new grain rather than stamping its original color rows.
        // This keeps material identity without restoring the same border on every arrangement.
        return OreCrystalGrain.rebuild(source, seed, variant, mineralMotif(source));
    }

    static ArgbImage synthesizeSurface(ArgbImage source, long seed, int variant) {
        int opaque = 0;
        for (int pixel : source.pixels()) {
            if (ArgbImage.alpha(pixel) != 0 && ArgbImage.alpha(pixel) != 255) {
                return synthesize(source, seed, variant);
            }
            if (ArgbImage.alpha(pixel) == 255) opaque++;
        }
        if (opaque > 0 && opaque < source.pixels().length && source.width() == source.height()) {
            return OreCrystalGrain.rebuild(source, seed, variant, mineralMotif(source));
        }
        return synthesize(source, seed, variant);
    }

    static Motif mineralMotif(ArgbImage source) {
        int size = source.width();
        double center = (size - 1) / 2.0D;
        long aligned = 0;
        long horizontal = 0;
        long vertical = 0;
        for (int y = 1; y < size - 1; y++) {
            for (int x = 1; x < size - 1; x++) {
                int pixel = source.get(x, y);
                long dx = difference(pixel, source.get(x + 1, y));
                long dy = difference(pixel, source.get(x, y + 1));
                horizontal += dx;
                vertical += dy;
                aligned += Math.abs(x - center) > Math.abs(y - center) ? dx : dy;
            }
        }
        double balance =
                (double) Math.abs(horizontal - vertical) / Math.max(1L, horizontal + vertical);
        if (aligned > (horizontal + vertical) * 0.72D)
            return new Motif(Double.NaN, 0.45D, true, 1.0D);
        if (vertical > horizontal * 1.16D) return new Motif(0.0D, 0.64D, false, balance);
        if (horizontal > vertical * 1.16D) return new Motif(Math.PI / 2.0D, 0.64D, false, balance);
        return new Motif(Double.NaN, 0.28D, false, balance);
    }

    record Motif(double direction, double strength, boolean rings, double coherence) {}

    private static long difference(int a, int b) {
        int red = ArgbImage.red(a) - ArgbImage.red(b);
        int green = ArgbImage.green(a) - ArgbImage.green(b);
        int blue = ArgbImage.blue(a) - ArgbImage.blue(b);
        return 2L * red * red + 4L * green * green + blue * blue;
    }

    private static boolean hasFrameOrTransparency(ArgbImage source) {
        int size = source.width();
        long edge = 0;
        long inner = 0;
        int innerCount = 0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int pixel = source.get(x, y);
                if (ArgbImage.alpha(pixel) != 255) return true;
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
}
