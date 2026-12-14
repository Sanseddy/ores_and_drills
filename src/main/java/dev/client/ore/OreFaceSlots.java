package dev.client.ore;

import dev.client.ore.speck.OreSpeckAnalysis;
import dev.client.ore.speck.OreSpeckLayout;
import java.util.Collections;
import java.util.List;

/** Allocates the existing atlas slots across the distinct surfaces of one ore model. */
record OreFaceSlots(List<Integer> faceGroups, List<Boolean> proceduralGroups) {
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

    int variant(int faceIndex, int positionVariant, int totalVariants) {
        int group = faceGroups.get(faceIndex);
        int groups = proceduralGroups.size();
        int variants = 1 + (totalVariants - 1 - group) / groups;
        return group + groups * (positionVariant % variants);
    }

    int positionVariant(int x, int y, int z, int faceSalt, int atlasVariants) {
        // Solid masks are visible enough for the regular speck lattice to form diagonal bands.
        int choices = atlasVariants * 2;
        return proceduralGroups.contains(Boolean.TRUE)
                ? OreSpeckLayout.solidVariantFor(x, y, z, faceSalt, choices)
                : OreSpeckLayout.variantFor(x, y, z, faceSalt, choices);
    }

    boolean procedural(int faceIndex) {
        return proceduralGroups.get(faceGroups.get(faceIndex));
    }

    record FaceAnalyses(List<OreSpeckAnalysis> groups, OreFaceSlots slots) {}
}
