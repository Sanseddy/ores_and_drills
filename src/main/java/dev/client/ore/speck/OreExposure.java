package dev.client.ore.speck;

import dev.world.level.levelgen.OreVisualStages;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;

/** A stable, progressively revealed mask over the original solid ore surface. */
final class OreExposure {
    private static final double[] COVERAGE = {
        0.05D, 0.09D, 0.15D, 0.23D, 0.33D, 0.45D, 0.58D, 0.72D, 0.86D, 1.0D
    };

    private final ArgbImage texture;
    private final int[] pixelOrder;

    OreExposure(ArgbImage texture, long seed, int variant) {
        this.texture = OreTextureSynthesis.synthesize(texture, seed ^ 0xD6E8FEB86659FD93L);
        int size = texture.width();
        Random random = new Random(seed);
        Shape shape = Shape.values()[Math.floorMod(variant, Shape.values().length)];
        List<Point> centers = centers(shape, random);
        List<Point> vein = shape == Shape.VEIN ? vein(random) : List.of();
        double angle = random.nextDouble() * Math.PI;
        double stretch = 0.55D + random.nextDouble() * 1.15D;
        double[] noise = new double[25];
        double[] warpX = new double[25];
        double[] warpY = new double[25];
        double[] fineNoise = new double[81];
        for (int i = 0; i < noise.length; i++) {
            noise[i] = random.nextDouble() * 2.0D - 1.0D;
            warpX[i] = random.nextDouble() * 2.0D - 1.0D;
            warpY[i] = random.nextDouble() * 2.0D - 1.0D;
        }
        for (int i = 0; i < fineNoise.length; i++) {
            fineNoise[i] = random.nextDouble() * 2.0D - 1.0D;
        }

        PriorityQueue<Pixel> frontier =
                new PriorityQueue<>(
                        Comparator.comparingDouble(Pixel::score).thenComparingInt(Pixel::index));
        boolean[] queued = new boolean[size * size];
        List<Point> anchors = shape == Shape.VEIN ? List.of(vein.getFirst()) : centers;
        for (Point anchor : anchors) {
            int x = Math.min(size - 1, (int) (anchor.x() * size));
            int y = Math.min(size - 1, (int) (anchor.y() * size));
            int index = y * size + x;
            if (!queued[index]) {
                queued[index] = true;
                frontier.add(new Pixel(index, -1.0D));
            }
        }
        if (shape == Shape.ISLANDS) {
            // Give each island a connected core before the remaining pixels compete.
            for (Point anchor : anchors) {
                int x = Math.min(size - 1, (int) (anchor.x() * size));
                int y = Math.min(size - 1, (int) (anchor.y() * size));
                int direction = random.nextInt(4);
                for (int step = 0; step < 2; step++) {
                    int dx = new int[] {1, 0, -1, 0}[(direction + step) % 4];
                    int dy = new int[] {0, 1, 0, -1}[(direction + step) % 4];
                    if (x + dx < 0 || x + dx >= size || y + dy < 0 || y + dy >= size) {
                        continue;
                    }
                    int index = (y + dy) * size + x + dx;
                    if (!queued[index]) {
                        queued[index] = true;
                        frontier.add(new Pixel(index, -0.5D));
                    }
                }
            }
        }
        pixelOrder = new int[size * size];
        int count = 0;
        while (!frontier.isEmpty()) {
            Pixel pixel = frontier.remove();
            pixelOrder[count++] = pixel.index();
            int x = pixel.index() % size;
            int y = pixel.index() / size;
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    if ((Math.abs(dx) + Math.abs(dy) != 1)
                            || x + dx < 0
                            || y + dy < 0
                            || x + dx >= size
                            || y + dy >= size) {
                        continue;
                    }
                    int next = (y + dy) * size + x + dx;
                    if (!queued[next]) {
                        queued[next] = true;
                        double px = (x + dx + 0.5D) / size;
                        double py = (y + dy + 0.5D) / size;
                        double distortedX = px + 0.17D * noise(px, py, warpX, 4);
                        double distortedY = py + 0.17D * noise(px, py, warpY, 4);
                        double distance =
                                shape == Shape.VEIN
                                        ? veinDistance(distortedX, distortedY, vein)
                                        : distance(distortedX, distortedY, centers, angle, stretch);
                        double score =
                                distance
                                        + 0.11D * noise(px, py, noise, 4)
                                        + 0.025D * noise(px, py, fineNoise, 8);
                        frontier.add(new Pixel(next, score));
                    }
                }
            }
        }
    }

    ArgbImage render(int stage) {
        int clamped = OreVisualStages.clamp(stage);
        if (clamped == OreVisualStages.COUNT - 1) {
            return texture;
        }
        int count = (int) Math.round(COVERAGE[clamped] * pixelOrder.length);
        int[] pixels = new int[pixelOrder.length];
        for (int index = 0; index < count; index++) {
            int position = pixelOrder[index];
            pixels[position] = texture.pixels()[position];
        }
        return new ArgbImage(texture.width(), texture.height(), pixels);
    }

    private static List<Point> centers(Shape shape, Random random) {
        int count = shape == Shape.ISLANDS ? 2 + random.nextInt(3) : 1;
        List<Point> points = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            Point best = null;
            for (int attempt = 0; attempt < 20; attempt++) {
                Point point =
                        new Point(
                                0.18D + random.nextDouble() * 0.64D,
                                0.18D + random.nextDouble() * 0.64D);
                double nearest =
                        points.stream()
                                .mapToDouble(
                                        other ->
                                                Math.hypot(
                                                        point.x() - other.x(),
                                                        point.y() - other.y()))
                                .min()
                                .orElse(1.0D);
                best = point;
                if (nearest >= 0.28D) {
                    break;
                }
            }
            points.add(best);
        }
        return points;
    }

    private static List<Point> vein(Random random) {
        int segments = 3 + random.nextInt(4);
        double angle = random.nextDouble() * Math.PI * 2.0D;
        double x = 0.28D + random.nextDouble() * 0.44D;
        double y = 0.28D + random.nextDouble() * 0.44D;
        List<Point> points = new ArrayList<>();
        points.add(new Point(x, y));
        for (int index = 0; index < segments; index++) {
            angle += (random.nextDouble() - 0.5D) * 2.3D;
            double length = 0.09D + random.nextDouble() * 0.16D;
            x = Math.max(0.12D, Math.min(0.88D, x + Math.cos(angle) * length));
            y = Math.max(0.12D, Math.min(0.88D, y + Math.sin(angle) * length));
            points.add(new Point(x, y));
        }
        return points;
    }

    private static double distance(
            double x, double y, List<Point> points, double angle, double stretch) {
        double nearest = Double.POSITIVE_INFINITY;
        for (Point point : points) {
            double dx = x - point.x();
            double dy = y - point.y();
            double u = dx * Math.cos(angle) + dy * Math.sin(angle);
            double v = -dx * Math.sin(angle) + dy * Math.cos(angle);
            nearest = Math.min(nearest, Math.hypot(u / stretch, v * stretch));
        }
        return nearest;
    }

    private static double veinDistance(double x, double y, List<Point> points) {
        double nearest = Double.POSITIVE_INFINITY;
        for (int index = 1; index < points.size(); index++) {
            Point a = points.get(index - 1);
            Point b = points.get(index);
            double dx = b.x() - a.x();
            double dy = b.y() - a.y();
            double length = dx * dx + dy * dy;
            double t =
                    length == 0.0D
                            ? 0.0D
                            : Math.max(
                                    0.0D,
                                    Math.min(1.0D, ((x - a.x()) * dx + (y - a.y()) * dy) / length));
            nearest = Math.min(nearest, Math.hypot(x - a.x() - t * dx, y - a.y() - t * dy));
        }
        return nearest;
    }

    private static double noise(double x, double y, double[] grid, int cells) {
        double gx = Math.min(cells - 0.001D, x * cells);
        double gy = Math.min(cells - 0.001D, y * cells);
        int ix = (int) gx;
        int iy = (int) gy;
        double u = gx - ix;
        double v = gy - iy;
        u = u * u * (3.0D - 2.0D * u);
        v = v * v * (3.0D - 2.0D * v);
        int width = cells + 1;
        double top = grid[iy * width + ix] * (1.0D - u) + grid[iy * width + ix + 1] * u;
        double bottom =
                grid[(iy + 1) * width + ix] * (1.0D - u) + grid[(iy + 1) * width + ix + 1] * u;
        return top * (1.0D - v) + bottom * v;
    }

    private enum Shape {
        LENS,
        ISLANDS,
        VEIN
    }

    private record Point(double x, double y) {}

    private record Pixel(int index, double score) {}
}
