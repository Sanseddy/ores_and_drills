package dev.client.ore.speck;

import dev.world.level.levelgen.OreVisualStages;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;

/** A single mineral-growth order, shared by every depletion stage of the same face. */
final class OreExposure {
    private static final double[] COVERAGE = {
        0.05D, 0.09D, 0.15D, 0.23D, 0.33D, 0.45D, 0.58D, 0.72D, 0.86D, 1.0D
    };
    private static final int GRID = 5;
    private static final int[] DX = {1, -1, 0, 0};
    private static final int[] DY = {0, 0, 1, -1};

    private final ArgbImage texture;
    private final int[] pixelOrder;

    OreExposure(ArgbImage original, long seed, int variant) {
        this.texture =
                OreTextureSynthesis.synthesizeSurface(
                        original, seed ^ 0xD6E8FEB86659FD93L, variant);
        this.pixelOrder =
                Arrays.stream(growthOrder(original, seed, variant))
                        .filter(index -> ArgbImage.alpha(original.pixels()[index]) >= 128)
                        .toArray();
    }

    /**
     * Spread from mineral nuclei through a face. Growth accumulates the resistance of every
     * traversed cell: it cannot jump to a detached patch just because that patch has a low score.
     * Each shape changes the conducting region (seam, band, plate, pockets); shared coarse noise
     * gives the front irregular edges without scattering single-pixel glitter over the host.
     */
    private static int[] growthOrder(ArgbImage original, long seed, int variant) {
        int width = original.width();
        int height = original.height();
        Random random = new Random(seed);
        Shape shape = Shape.of(variant, random).openAtEdges(original, random);
        double[] fault = lattice(random);
        double[] roughness = lattice(random);
        double[] resistance = new double[width * height];
        for (int i = 0; i < resistance.length; i++) {
            double x = (i % width + 0.5D) / width;
            double y = (i / width + 0.5D) / height;
            double guide = shape.guide(x, y);
            double broad = noise(fault, x, y);
            double fine = noise(roughness, 1.0D - y, x);
            resistance[i] =
                    Math.max(
                            0.20D,
                            0.62D + Math.min(2.25D, guide * 6.8D) + 0.30D * broad + 0.17D * fine);
        }

        int[] order = new int[resistance.length];
        double[] best = new double[order.length];
        Arrays.fill(best, Double.POSITIVE_INFINITY);
        PriorityQueue<Visit> queue =
                new PriorityQueue<>(
                        Comparator.comparingDouble(Visit::distance).thenComparingInt(Visit::index));
        for (int i = 0; i < shape.nuclei().size(); i++) {
            Point p = shape.nuclei().get(i);
            int x = Math.min(width - 1, (int) (p.x() * width));
            int y = Math.min(height - 1, (int) (p.y() * height));
            int index = y * width + x;
            double start = i * 0.24D / Math.min(width, height);
            if (start < best[index]) {
                best[index] = start;
                queue.add(new Visit(index, start));
            }
        }

        int count = 0;
        while (!queue.isEmpty()) {
            Visit visit = queue.remove();
            int here = visit.index();
            if (visit.distance() != best[here]) continue;
            order[count++] = here;
            int x = here % width;
            int y = here / width;
            for (int d = 0; d < DX.length; d++) {
                int nx = x + DX[d];
                int ny = y + DY[d];
                if (nx < 0 || nx >= width || ny < 0 || ny >= height) continue;
                int next = ny * width + nx;
                double step = DX[d] != 0 ? 1.0D / width : 1.0D / height;
                double candidate = visit.distance() + (resistance[here] + resistance[next]) * step;
                if (candidate < best[next]) {
                    best[next] = candidate;
                    queue.add(new Visit(next, candidate));
                }
            }
        }
        return order;
    }

    ArgbImage render(int stage) {
        int clamped = OreVisualStages.clamp(stage);
        if (clamped == OreVisualStages.COUNT - 1) return texture;
        int count =
                pixelOrder.length == 0
                        ? 0
                        : Math.max(1, (int) Math.round(COVERAGE[clamped] * pixelOrder.length));
        int[] pixels = new int[texture.pixels().length];
        for (int i = 0; i < count; i++) {
            int position = pixelOrder[i];
            pixels[position] = texture.pixels()[position];
        }
        return new ArgbImage(texture.width(), texture.height(), pixels);
    }

    private record Shape(List<Point> nuclei, List<Seam> seams) {
        static Shape of(int variant, Random random) {
            double angle = random.nextDouble() * 2.0D * Math.PI;
            Point core =
                    new Point(
                            0.29D + 0.42D * random.nextDouble(),
                            0.29D + 0.42D * random.nextDouble());
            Point a = core.offset(angle, 0.34D);
            Point b = core.offset(angle + Math.PI + 0.30D, 0.33D);
            Point branch = core.offset(angle + 1.10D, 0.32D);
            List<Point> nuclei = new ArrayList<>();
            List<Seam> seams = new ArrayList<>();
            switch (Math.floorMod(variant, 12)) {
                case 0 -> { // One plate with two irregular arms.
                    nuclei.add(core);
                    seams.add(new Seam(a, core));
                    seams.add(new Seam(core, b));
                }
                case 1 -> { // Separate pockets that approach one another as the face fills.
                    nuclei.add(a);
                    nuclei.add(b);
                    nuclei.add(branch);
                }
                case 2 -> { // A curved seam with a short branch.
                    nuclei.add(core);
                    Point knee = core.offset(angle - 0.38D, 0.18D);
                    seams.add(new Seam(b, core));
                    seams.add(new Seam(core, knee));
                    seams.add(new Seam(knee, a.offset(angle + 0.86D, 0.15D)));
                    seams.add(new Seam(knee, branch));
                }
                case 3 -> { // A mineral chip coming in from the edge.
                    Point edge = new Point(0.5D, 0.5D).offset(angle, 0.80D);
                    nuclei.add(edge);
                    seams.add(new Seam(edge, core));
                    seams.add(new Seam(core, branch));
                }
                case 4 -> { // Two fragments linked by a broken, dogleg seam.
                    nuclei.add(a);
                    nuclei.add(b);
                    Point knee = core.offset(angle + 1.57D, 0.15D + random.nextDouble() * 0.13D);
                    seams.add(new Seam(a, knee));
                    seams.add(new Seam(knee, b));
                }
                case 5 -> { // A compact slab and a short satellite streak.
                    nuclei.add(core);
                    nuclei.add(branch);
                    seams.add(new Seam(core, core.offset(angle, 0.24D)));
                    seams.add(new Seam(branch, branch.offset(angle + 0.66D, 0.25D)));
                }
                case 6 -> { // Staggered shelves, not a closed rim around the middle.
                    Point hinge = core.offset(angle + 0.53D, 0.17D);
                    nuclei.add(a);
                    nuclei.add(hinge);
                    seams.add(new Seam(a, hinge));
                    seams.add(new Seam(hinge, b.offset(angle + 0.98D, 0.22D)));
                    seams.add(new Seam(core, branch));
                }
                case 7 -> { // Short parallel seams separated by a strip of host rock.
                    Point mid = new Point(0.5D, 0.5D);
                    for (int sign : new int[] {-1, 1}) {
                        Point row = mid.offset(angle + sign * Math.PI / 2.0D, 0.18D);
                        nuclei.add(row);
                        seams.add(
                                new Seam(
                                        row.offset(angle, 0.30D),
                                        row.offset(angle + Math.PI, 0.30D)));
                    }
                }
                case 8 -> { // A fan anchored at one corner.
                    Point corner =
                            new Point(
                                    Math.cos(angle) > 0.0D ? 0.93D : 0.07D,
                                    Math.sin(angle) > 0.0D ? 0.93D : 0.07D);
                    double inward = Math.atan2(0.5D - corner.y(), 0.5D - corner.x());
                    nuclei.add(corner);
                    Point fork = corner.offset(inward, 0.24D);
                    seams.add(new Seam(corner, fork));
                    seams.add(new Seam(fork, fork.offset(inward - 0.72D, 0.35D)));
                    seams.add(new Seam(fork, fork.offset(inward + 0.72D, 0.35D)));
                }
                case 9 -> { // A star-shaped fault junction.
                    Point junction = new Point(0.5D, 0.5D);
                    nuclei.add(junction);
                    for (int i = 0; i < 4; i++) {
                        seams.add(
                                new Seam(
                                        junction,
                                        junction.offset(
                                                angle + i * Math.PI / 2.0D,
                                                0.24D + random.nextDouble() * 0.21D)));
                    }
                }
                case 10 -> { // A face of scattered chips; keep the centre clear at low fill.
                    Point middle = new Point(0.5D, 0.5D);
                    for (int i = 0; i < 5; i++) {
                        nuclei.add(
                                middle.offset(
                                        angle + i * 2.0D * Math.PI / 5.0D,
                                        0.30D + random.nextDouble() * 0.10D));
                    }
                }
                default -> { // A bent ribbon with mineral at both ends and the centre.
                    Point mid = new Point(0.5D, 0.5D);
                    Point left = mid.offset(angle + Math.PI, 0.43D);
                    Point right = mid.offset(angle, 0.43D);
                    Point k1 = mid.offset(angle + 2.11D, 0.26D);
                    Point k2 = mid.offset(angle - 1.03D, 0.26D);
                    nuclei.add(left);
                    nuclei.add(mid);
                    nuclei.add(right);
                    seams.add(new Seam(left, k1));
                    seams.add(new Seam(k1, mid));
                    seams.add(new Seam(mid, k2));
                    seams.add(new Seam(k2, right));
                }
            }
            return new Shape(nuclei, seams);
        }

        /**
         * Break the host border from the first stage. Grow short diagonal inlets from two
         * independently offset sides, without favoring the entire perimeter. Use the real alpha
         * footprint so that cut models do not grow from empty space.
         */
        Shape openAtEdges(ArgbImage face, Random random) {
            int w = face.width();
            int h = face.height();
            int left = w, right = -1, top = h, bottom = -1;
            for (int i = 0; i < face.pixels().length; i++) {
                if (ArgbImage.alpha(face.pixels()[i]) < 128) continue;
                left = Math.min(left, i % w);
                right = Math.max(right, i % w);
                top = Math.min(top, i / w);
                bottom = Math.max(bottom, i / w);
            }
            if (right < 0) return this;
            List<Point> sources = new ArrayList<>();
            List<Seam> paths = new ArrayList<>(seams);
            int firstSide = random.nextInt(4);
            int secondSide =
                    (firstSide + (random.nextDouble() < 0.70D ? 2 : 1 + 2 * random.nextInt(2))) % 4;
            for (int side : new int[] {firstSide, secondSide}) {
                double offset = 0.15D + 0.70D * random.nextDouble();
                double x =
                        switch (side) {
                            case 0 -> (left + 0.5D) / w;
                            case 1 -> (right + 0.5D + (left - right) * offset) / w;
                            case 2 -> (right + 0.5D) / w;
                            default -> (left + 0.5D + (right - left) * offset) / w;
                        };
                double y =
                        switch (side) {
                            case 0 -> (top + 0.5D + (bottom - top) * offset) / h;
                            case 1 -> (top + 0.5D) / h;
                            case 2 -> (bottom + 0.5D + (top - bottom) * offset) / h;
                            default -> (bottom + 0.5D) / h;
                        };
                Point mouth = nearestOpaque(face, x, y);
                if (sources.contains(mouth)) continue;
                if (sources.isEmpty() || nuclei.size() > 1) sources.add(mouth);
                Point target =
                        nuclei.stream()
                                .min(
                                        Comparator.comparingDouble(
                                                p ->
                                                        Math.hypot(
                                                                p.x() - mouth.x(),
                                                                p.y() - mouth.y())))
                                .orElseThrow();
                Point bend =
                        new Point(
                                        lerp(mouth.x(), target.x(), 0.64D),
                                        lerp(mouth.y(), target.y(), 0.64D))
                                .offset(
                                        Math.atan2(target.y() - mouth.y(), target.x() - mouth.x())
                                                + (random.nextBoolean() ? 1 : -1) * Math.PI / 2.0D,
                                        0.10D);
                paths.add(new Seam(mouth, bend));
                paths.add(new Seam(bend, target));
            }
            // Shapes drawn as one connected vein still have one origin. The
            // interior nucleus guides growth but is not a second starting island.
            if (nuclei.size() > 1) {
                for (Point nucleus : nuclei) {
                    if (!sources.contains(nucleus)) sources.add(nucleus);
                }
            }
            return new Shape(sources, paths);
        }

        private static Point nearestOpaque(ArgbImage face, double x, double y) {
            double best = Double.POSITIVE_INFINITY;
            Point result = new Point(x, y);
            for (int i = 0; i < face.pixels().length; i++) {
                if (ArgbImage.alpha(face.pixels()[i]) < 128) continue;
                double u = (i % face.width() + 0.5D) / face.width();
                double v = (i / face.width() + 0.5D) / face.height();
                double distance = (u - x) * (u - x) + (v - y) * (v - y);
                if (distance < best) {
                    best = distance;
                    result = new Point(u, v);
                }
            }
            return result;
        }

        double guide(double x, double y) {
            double nearest = 1.0D;
            for (int i = 0; i < seams.size(); i++) {
                nearest = Math.min(nearest, seams.get(i).distance(x, y) * 0.65D);
            }
            for (int i = 0; i < nuclei.size(); i++) {
                Point point = nuclei.get(i);
                nearest = Math.min(nearest, Math.hypot(x - point.x(), y - point.y()));
            }
            return nearest;
        }
    }

    private record Point(double x, double y) {
        Point offset(double angle, double distance) {
            return new Point(
                    clamp(x + Math.cos(angle) * distance), clamp(y + Math.sin(angle) * distance));
        }

        private static double clamp(double value) {
            return Math.clamp(value, 0.04D, 0.96D);
        }
    }

    private record Seam(Point from, Point to) {
        double distance(double x, double y) {
            double dx = to.x() - from.x();
            double dy = to.y() - from.y();
            double lengthSquared = dx * dx + dy * dy;
            double projection =
                    lengthSquared == 0.0D
                            ? 0.0D
                            : Math.clamp(
                                    ((x - from.x()) * dx + (y - from.y()) * dy) / lengthSquared,
                                    0.0D,
                                    1.0D);
            return Math.hypot(x - from.x() - dx * projection, y - from.y() - dy * projection);
        }
    }

    private static double[] lattice(Random random) {
        double[] values = new double[GRID * GRID];
        for (int i = 0; i < values.length; i++) values[i] = random.nextDouble() * 2.0D - 1.0D;
        return values;
    }

    private static double noise(double[] values, double x, double y) {
        double gx = x * (GRID - 1);
        double gy = y * (GRID - 1);
        int ix = Math.min(GRID - 2, (int) gx);
        int iy = Math.min(GRID - 2, (int) gy);
        double u = smooth(gx - ix);
        double v = smooth(gy - iy);
        int i = iy * GRID + ix;
        return lerp(
                lerp(values[i], values[i + 1], u),
                lerp(values[i + GRID], values[i + GRID + 1], u),
                v);
    }

    private static double smooth(double value) {
        return value * value * (3.0D - 2.0D * value);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private record Visit(int index, double distance) {}
}
