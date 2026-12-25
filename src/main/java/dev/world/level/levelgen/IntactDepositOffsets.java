package dev.world.level.levelgen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Stable near-to-far translations of a single, unchanged body. */
final class IntactDepositOffsets {
    static final List<Offset> SMALL = make(16, 16, 2);
    static final List<Offset> COMPACT = make(32, 48, 4);

    private IntactDepositOffsets() {}

    private static List<Offset> make(int radiusXZ, int radiusY, int outerStep) {
        List<Offset> result = new ArrayList<>();
        for (int dx = -radiusXZ; dx <= radiusXZ; dx++) {
            for (int dy = -radiusY; dy <= radiusY; dy++) {
                for (int dz = -radiusXZ; dz <= radiusXZ; dz++) {
                    if (Math.max(Math.abs(dy), Math.max(Math.abs(dx), Math.abs(dz))) > 3
                            && (dx % outerStep != 0 || dy % outerStep != 0 || dz % outerStep != 0))
                        continue;
                    result.add(new Offset(dx, dy, dz));
                }
            }
        }
        result.sort(
                Comparator.comparingInt(Offset::distanceSquared)
                        .thenComparingInt(offset -> Math.abs(offset.y()))
                        .thenComparingInt(Offset::x)
                        .thenComparingInt(Offset::z)
                        .thenComparingInt(Offset::y));
        return List.copyOf(result);
    }

    record Offset(int x, int y, int z) {
        int distanceSquared() {
            return x * x + y * y + z * z;
        }
    }
}
