package dev.world.level.levelgen;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/** Resolves candidates from exactly one tier's generation grid and seed space. */
public interface TierDepositResolver {
    OreDepositTier tier();

    DepositTierLayout layout();

    long tierSalt();

    List<DepositCandidate> getCandidatesForCell(
            ServerLevel level, int cellX, int cellZ, ResourceLocation requestedOre);

    /** Rolls material and source biome; defers terrain sampling and relocation. */
    default Optional<Supplier<List<DepositCandidate>>> prepareCandidatesForCell(
            ServerLevel level, int cellX, int cellZ, ResourceLocation requestedOre) {
        return Optional.of(() -> getCandidatesForCell(level, cellX, cellZ, requestedOre));
    }

    DepositCandidate createCandidateForSourceChunk(
            ServerLevel level,
            int chunkX,
            int chunkZ,
            ResourceLocation oreId,
            String materialKey,
            float sizeMultiplier);

    long sourceChunkKey(int cellX, int cellZ);
}
