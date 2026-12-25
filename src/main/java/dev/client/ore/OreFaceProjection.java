package dev.client.ore;

import dev.client.ore.speck.ArgbImage;
import java.util.List;

/** Projects a baked face into block coordinates, keeping its actual UV region and silhouette. */
record OreFaceProjection(Vertex a, Vertex b, Vertex c, Vertex d) {
    record Vertex(double x, double y, double u, double v, double depth) {}

    record Raster(ArgbImage image, double[] depth) {}

    record Surface(ArgbImage image, boolean opaqueOnGeometry) {}

    Raster sample(ArgbImage texture, int size) {
        int[] pixels = new int[size * size];
        double[] depth = new double[pixels.length];
        java.util.Arrays.fill(depth, Double.NEGATIVE_INFINITY);
        for (int y = 0; y < size; y++) {
            double py = (y + 0.5D) / size;
            for (int x = 0; x < size; x++) {
                double px = (x + 0.5D) / size;
                int index = x + y * size;
                if (!paint(px, py, a, b, c, texture, pixels, depth, index)) {
                    paint(px, py, a, c, d, texture, pixels, depth, index);
                }
            }
        }
        return new Raster(new ArgbImage(size, size, pixels), depth);
    }

    private static boolean paint(
            double x,
            double y,
            Vertex a,
            Vertex b,
            Vertex c,
            ArgbImage source,
            int[] pixels,
            double[] depths,
            int index) {
        double denominator = (b.y() - c.y()) * (a.x() - c.x()) + (c.x() - b.x()) * (a.y() - c.y());
        if (Math.abs(denominator) < 1.0E-9D) return false;
        double w = ((b.y() - c.y()) * (x - c.x()) + (c.x() - b.x()) * (y - c.y())) / denominator;
        double q = ((c.y() - a.y()) * (x - c.x()) + (a.x() - c.x()) * (y - c.y())) / denominator;
        double r = 1.0D - w - q;
        if (Math.min(w, Math.min(q, r)) < -1.0E-7D) return false;
        double u = w * a.u() + q * b.u() + r * c.u();
        double v = w * a.v() + q * b.v() + r * c.v();
        int sx = Math.clamp((int) Math.floor(source.width() * u), 0, source.width() - 1);
        int sy = Math.clamp((int) Math.floor(source.height() * v), 0, source.height() - 1);
        pixels[index] = source.get(sx, sy);
        depths[index] = w * a.depth() + q * b.depth() + r * c.depth();
        return true;
    }

    static Surface layered(List<Raster> layers, int size) {
        int[] pixels = new int[size * size];
        int[] order = new int[layers.size()];
        boolean opaque = true;
        boolean any = false;
        for (int p = 0; p < pixels.length; p++) {
            int count = 0;
            for (int layer = 0; layer < layers.size(); layer++) {
                double z = layers.get(layer).depth()[p];
                if (!Double.isFinite(z)) continue;
                int j = count++;
                while (j > 0 && layers.get(order[j - 1]).depth()[p] > z + 1.0E-7D) {
                    order[j] = order[j - 1];
                    j--;
                }
                order[j] = layer;
            }
            if (count == 0) continue;
            any = true;
            for (int i = 0; i < count; i++) {
                int upper = layers.get(order[i]).image().pixels()[p];
                pixels[p] = ArgbImage.blend(pixels[p], upper);
            }
            opaque &= ArgbImage.alpha(pixels[p]) == 255;
        }
        return new Surface(new ArgbImage(size, size, pixels), any && opaque);
    }
}
