package dev.client.ore.speck;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Random;

/** Builds one periodic material field, without a dark rim or contrast ramp at each block. */
final class OreContinuousGrain {
    private static final int CELLS_PER_BLOCK = 3;

    private OreContinuousGrain() {}

    static ArgbImage build(ArgbImage original, long seed, int columns, int rows) {
        int step = original.width() - 1;
        int width = step * columns;
        int height = step * rows;
        Random random = new Random(seed);
        int cellWidth = columns * CELLS_PER_BLOCK;
        int cellHeight = rows * CELLS_PER_BLOCK;
        Cell[] cells = new Cell[cellWidth * cellHeight];
        OreTextureSynthesis.Motif motif = OreTextureSynthesis.mineralMotif(original);
        boolean layered = Double.isFinite(motif.direction());
        double stretchX = !layered ? 1 : motif.direction() == 0 ? 0.62 : 1.41;
        double stretchY = !layered ? 1 : motif.direction() == 0 ? 1.41 : 0.62;
        for (int i = 0; i < cells.length; i++) {
            cells[i] =
                    new Cell(
                            random.nextDouble(0.13, 0.87),
                            random.nextDouble(0.13, 0.87),
                            random.nextDouble(),
                            random.nextDouble(),
                            random.nextDouble());
        }
        int[] palette =
                Arrays.stream(original.pixels())
                        .mapToObj(value -> value)
                        .sorted(
                                Comparator.comparingInt(OreContinuousGrain::light)
                                        .thenComparingInt(Integer::intValue))
                        .mapToInt(Integer::intValue)
                        .toArray();
        double sourceRange = Math.max(30, light(palette[palette.length - 1]) - light(palette[0]));
        double sourceMid = (light(palette[palette.length - 1]) + light(palette[0])) * 0.5;
        double phase = random.nextDouble(0, 2 * Math.PI);
        // Small grains still fill the gaps. A second, independently offset field carries the
        // parent face's actual larger motifs; it is not sampled in Minecraft block coordinates.
        Exemplar[] exemplars = new Exemplar[columns * rows];
        for (int i = 0; i < exemplars.length; i++) {
            double turn = random.nextDouble(-1, 1) * (motif.rings() ? .57 : .13);
            exemplars[i] =
                    new Exemplar(
                            random.nextDouble(.10, .90),
                            random.nextDouble(.10, .90),
                            random.nextDouble(.61, .85),
                            random.nextDouble(.61, .83),
                            Math.cos(turn),
                            Math.sin(turn),
                            random.nextDouble(0, 2 * Math.PI),
                            random.nextBoolean());
        }
        double motifWeight = motif.rings() ? .46 : Math.min(.90, .10 + motif.coherence() * 1.95);
        Rank[] ranked = new Rank[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double u = (double) x * cellWidth / width;
                double v = (double) y * cellHeight / height;
                double angleU = u * (2 * Math.PI / cellWidth);
                double angleV = v * (2 * Math.PI / cellHeight);
                double wx =
                        u
                                + .19 * Math.sin(2 * angleU - 3 * angleV + phase)
                                + .10 * Math.cos(5 * angleV + phase);
                double wy =
                        v
                                + .20 * Math.sin(3 * angleU + 2 * angleV - phase)
                                + .09 * Math.cos(7 * angleU - phase);
                Facet facet = nearest(cells, cellWidth, cellHeight, wx, wy, stretchX, stretchY);
                double edge = Math.min(1, (facet.runnerUp() - facet.distance()) * 4.1);
                double grain =
                        facet.cell().tone() * .37
                                + .26 * edge
                                - .20 * facet.distance()
                                + .22 * facet.dx()
                                - .14 * facet.dy();
                // Reuse the original micro-structure at varying offsets within mineral facets.
                // Its different scale, position and weight keep it from stamping a block border.
                double sampleU = facet.cell().sourceU() + facet.dx() * .47 + facet.dy() * .16;
                double sampleV = facet.cell().sourceV() + facet.dy() * .47 - facet.dx() * .14;
                double sourceTone = (sample(original, sampleU, sampleV) - sourceMid) / sourceRange;
                double contour = sourceTone * motif.strength() * (.35 + .65 * edge) * .55;
                double fine = .10 * Math.sin(17 * angleU + 13 * angleV + 1.8 * edge + phase);
                Impression macro =
                        impression(
                                original,
                                exemplars,
                                columns,
                                rows,
                                wx / CELLS_PER_BLOCK,
                                wy / CELLS_PER_BLOCK,
                                sourceMid,
                                sourceRange);
                double hold = Math.min(1, macro.weight() * 1.35) * motifWeight;
                double micros = grain + contour + fine;
                double form = 1.24 * macro.tone() + .29 + .12 * (grain - .25) + .12 * fine;
                ranked[y * width + x] = new Rank(y * width + x, micros * (1 - hold) + form * hold);
            }
        }
        Arrays.sort(ranked, Comparator.comparingDouble(Rank::value).thenComparingInt(Rank::index));
        int[] pixels = new int[ranked.length];
        for (int i = 0; i < ranked.length; i++) {
            pixels[ranked[i].index()] = palette[(int) ((long) i * palette.length / ranked.length)];
        }
        ArgbImage field = new ArgbImage(width, height, pixels);
        // Pixel contours with strong radial organization should not be inferred from tone
        // ranks alone. Transfer the source outline on top, with a feathered exterior.
        return motif.rings()
                ? OreRadialContours.transfer(original, field, seed, columns, rows)
                : field;
    }

    private static Impression impression(
            ArgbImage original,
            Exemplar[] patches,
            int cols,
            int rows,
            double x,
            double y,
            double middle,
            double range) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        double total = 0, dominance = 0, colors = 0;
        for (int cy = iy - 1; cy <= iy + 1; cy++)
            for (int cx = ix - 1; cx <= ix + 1; cx++) {
                Exemplar p = patches[Math.floorMod(cy, rows) * cols + Math.floorMod(cx, cols)];
                double xx = x - cx - p.x(), yy = y - cy - p.y();
                double u = (xx * p.cos() + yy * p.sin()) / p.rx();
                double v = (yy * p.cos() - xx * p.sin()) / p.ry();
                double t =
                        Math.clamp(
                                (1.1
                                                - Math.hypot(u, v) * .28
                                                - Math.max(Math.abs(u), Math.abs(v)) * .72)
                                        / .56,
                                0,
                                1);
                if (t == 0) continue;
                double weight = t * t * (3 - 2 * t);
                double jx = .045 * Math.sin(v * 7.7 + p.phase());
                double jy = .045 * Math.sin(u * 8.3 - p.phase());
                double srcU = Math.clamp(.50 + (p.flip() ? -u : u) * .44 + jx, 0, .999);
                double srcV = Math.clamp(.50 + v * .44 + jy, 0, .999);
                double local = weight * weight * weight;
                colors += local * (sample(original, srcU, srcV) - middle) / range;
                dominance += local;
                total += weight;
            }
        return total == 0 ? new Impression(0, 0) : new Impression(colors / dominance, total);
    }

    private static Facet nearest(
            Cell[] cells,
            int width,
            int height,
            double x,
            double y,
            double stretchX,
            double stretchY) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        double closest = Double.POSITIVE_INFINITY, runner = Double.POSITIVE_INFINITY;
        double dx = 0, dy = 0;
        Cell selected = cells[0];
        for (int cy = iy - 1; cy <= iy + 1; cy++)
            for (int cx = ix - 1; cx <= ix + 1; cx++) {
                Cell cell = cells[Math.floorMod(cy, height) * width + Math.floorMod(cx, width)];
                double sx = x - cx - cell.x();
                double sy = y - cy - cell.y();
                double d = sx * sx * stretchX + sy * sy * stretchY;
                if (d < closest) {
                    runner = closest;
                    closest = d;
                    dx = sx;
                    dy = sy;
                    selected = cell;
                } else if (d < runner) {
                    runner = d;
                }
            }
        return new Facet(selected, closest, runner, dx, dy);
    }

    private static double sample(ArgbImage source, double u, double v) {
        double x = u * source.width(), y = v * source.height();
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        int a = Math.floorMod(ix, source.width()), b = (a + 1) % source.width();
        int c = Math.floorMod(iy, source.height()), d = (c + 1) % source.height();
        double dx = x - ix, dy = y - iy;
        return (1 - dy) * ((1 - dx) * light(source.get(a, c)) + dx * light(source.get(b, c)))
                + dy * ((1 - dx) * light(source.get(a, d)) + dx * light(source.get(b, d)));
    }

    private static int light(int pixel) {
        return (54 * ArgbImage.red(pixel)
                        + 183 * ArgbImage.green(pixel)
                        + 19 * ArgbImage.blue(pixel))
                >> 8;
    }

    private record Cell(double x, double y, double tone, double sourceU, double sourceV) {}

    private record Facet(Cell cell, double distance, double runnerUp, double dx, double dy) {}

    private record Exemplar(
            double x,
            double y,
            double rx,
            double ry,
            double cos,
            double sin,
            double phase,
            boolean flip) {}

    private record Impression(double tone, double weight) {}

    private record Rank(int index, double value) {}
}
