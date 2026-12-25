package dev.client.ore;

import dev.client.ore.speck.OreSpeckAnalysis;
import dev.client.ore.speck.OreSpeckLayout;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.Direction;

/** Maps material faces to the regular atlas banks, plus a bounded spill bank for solid ores. */
record OreFaceSlots(
        List<Integer> faceGroups,
        List<Boolean> proceduralGroups,
        int spillStart,
        int spillCount,
        int connectedGroups) {
    static final int SOLID_VARIANTS = 12;
    static final int SPILL_CAPACITY = 256;

    OreFaceSlots(List<Integer> faceGroups, List<Boolean> proceduralGroups) {
        this(faceGroups, proceduralGroups, 0, 0, 0);
    }

    static final OreFaceSlots UNIFORM = uniform(false);

    static OreFaceSlots uniform(boolean procedural) {
        return new OreFaceSlots(Collections.nCopies(6, 0), List.of(procedural));
    }

    static FaceAnalyses resolve(List<Integer> faceGroups, List<OreSpeckAnalysis> analyses) {
        OreSpeckAnalysis extracted = null;
        int bestPixels = 0;
        for (OreSpeckAnalysis analysis : analyses) {
            int pixels = analysis.totalPixels();
            if (pixels == 0) {
                continue;
            }
            if (extracted == null
                    || analysis.source() == OreSpeckAnalysis.Source.HOST_PALETTE
                            && extracted.source() != OreSpeckAnalysis.Source.HOST_PALETTE
                    || analysis.source() == extracted.source() && pixels > bestPixels) {
                extracted = analysis;
                bestPixels = pixels;
            }
        }
        if (extracted != null) {
            // Once the block has a mineral mask, every face uses its layouts and depletion traces.
            return new FaceAnalyses(List.of(extracted), UNIFORM);
        }

        List<Boolean> procedural =
                analyses.stream()
                        .map(analysis -> analysis.source() == OreSpeckAnalysis.Source.PROCEDURAL)
                        .toList();
        return new FaceAnalyses(
                List.copyOf(analyses), new OreFaceSlots(List.copyOf(faceGroups), procedural));
    }

    /** Larger sprites get fewer layouts to bound the block atlas footprint. */
    static int variantCount(int resolution) {
        return resolution <= 16 ? 12 : 8;
    }

    boolean usesSolidBank() {
        // Any ore with extracted specks is already normalized to UNIFORM by resolve().
        return proceduralGroups.contains(Boolean.TRUE);
    }

    OreFaceSlots withSpill(int regularSlots, int start, int available) {
        if (!usesSolidBank()) return this;
        int needed = Math.max(0, proceduralGroups.size() * SOLID_VARIANTS - 2 * regularSlots);
        int count = Math.min(needed, available);
        return count == 0
                ? this
                : new OreFaceSlots(faceGroups, proceduralGroups, start, count, connectedGroups);
    }

    OreFaceSlots withConnectedGroups(int groups) {
        return groups == connectedGroups
                ? this
                : new OreFaceSlots(faceGroups, proceduralGroups, spillStart, spillCount, groups);
    }

    boolean connected(int faceIndex) {
        return (connectedGroups & (1 << faceGroups.get(faceIndex))) != 0;
    }

    static int connectedVariant(int x, int y, int z, Direction face) {
        // Match the projected face axes in OreQuadUv, independent of host UV rotation.
        return switch (face) {
            case DOWN -> OreSpeckLayout.connectedVariantFor(x, -z, y, face.ordinal());
            case UP -> OreSpeckLayout.connectedVariantFor(x, z, y, face.ordinal());
            case NORTH -> OreSpeckLayout.connectedVariantFor(-x, -y, z, face.ordinal());
            case SOUTH -> OreSpeckLayout.connectedVariantFor(x, -y, z, face.ordinal());
            case WEST -> OreSpeckLayout.connectedVariantFor(z, -y, x, face.ordinal());
            case EAST -> OreSpeckLayout.connectedVariantFor(-z, -y, x, face.ordinal());
        };
    }

    int connectedVariantKey(int x, int y, int z, Direction side) {
        if (connectedGroups == 0) return 0;
        if (side != null) return connected(side.ordinal()) ? connectedVariant(x, y, z, side) : 0;
        int packed = 0;
        // Only needed for models that emit unculled quads of multiple directions.
        for (Direction face : Direction.values()) {
            if (connected(face.ordinal()))
                packed |= connectedVariant(x, y, z, face) << (4 * face.ordinal());
        }
        return packed;
    }

    int layoutCount(int regularSlots) {
        return usesSolidBank()
                ? Math.min(proceduralGroups.size() * SOLID_VARIANTS, 2 * regularSlots + spillCount)
                : regularSlots;
    }

    int variant(int faceIndex, int positionVariant, int totalVariants) {
        int group = faceGroups.get(faceIndex);
        int groups = proceduralGroups.size();
        int variants = 1 + (totalVariants - 1 - group) / groups;
        return group + groups * (positionVariant % variants);
    }

    int positionVariant(int x, int y, int z, int faceSalt, int atlasVariants) {
        // Solid masks are visible enough for the regular speck lattice to form diagonal bands.
        int choices = atlasVariants * 2;
        return usesSolidBank()
                ? OreSpeckLayout.solidVariantFor(x, y, z, faceSalt, SOLID_VARIANTS)
                : OreSpeckLayout.variantFor(x, y, z, faceSalt, choices);
    }

    boolean procedural(int faceIndex) {
        return proceduralGroups.get(faceGroups.get(faceIndex));
    }

    record FaceAnalyses(List<OreSpeckAnalysis> groups, OreFaceSlots slots) {}
}
