package dev.world.level.levelgen;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

abstract class AbstractTierDepositResolver implements TierDepositResolver {
    private final OreDepositTier tier;

    AbstractTierDepositResolver(OreDepositTier tier) {
        this.tier = tier;
    }

    @Override
    public final OreDepositTier tier() {
        return tier;
    }

    @Override
    public DepositTierLayout layout() {
        return DepositLayouts.forTier(tier);
    }

    @Override
    public final long tierSalt() {
        return DepositLayouts.tierSalt(tier);
    }

    @Override
    public long sourceChunkKey(int cellX, int cellZ) {
        return DepositLayouts.anchorChunkKey(tier, cellX, cellZ);
    }

    @Override
    public List<DepositCandidate> getCandidatesForCell(
            ServerLevel level, int cellX, int cellZ, ResourceLocation requestedOre) {
        return prepareCandidatesForCell(level, cellX, cellZ, requestedOre)
                .map(Supplier::get)
                .orElseGet(List::of);
    }

    @Override
    public Optional<Supplier<List<DepositCandidate>>> prepareCandidatesForCell(
            ServerLevel level, int cellX, int cellZ, ResourceLocation requestedOre) {
        if (!DepositCandidateResolver.isTaggedOre(requestedOre)
                || tier.index() < OreDepositFeature.TIER_MEDIUM) {
            // Automatic TINY/SMALL follow the original attempt stream, not the cell grid.
            return Optional.empty();
        }
        Block ore = BuiltInRegistries.BLOCK.get(requestedOre);
        String materialKey = OreUnifier.materialKeyFor(ore);
        if (materialKey.isEmpty()) return Optional.empty();

        // Layout keys keep X in the high half, unlike ChunkPos keys.
        long sourceChunk = sourceChunkKey(cellX, cellZ);
        int chunkX = DepositLayouts.chunkX(sourceChunk);
        int chunkZ = DepositLayouts.chunkZ(sourceChunk);
        List<OreGenerationWeights.SourceContext> contexts =
                OreGenerationWeights.sourceContexts(level.dimension().location(), materialKey);
        if (contexts.isEmpty()) {
            if (!OreDepositFeature.predictsMaterialForChunk(
                    level, chunkX, chunkZ, tier.index(), materialKey)) return Optional.empty();
            return Optional.of(
                    () -> {
                        DepositCandidate candidate =
                                OreDepositFeature.fitCompactCandidate(
                                        level,
                                        tier.index(),
                                        null,
                                        createCandidateForSourceChunk(
                                                level,
                                                chunkX,
                                                chunkZ,
                                                requestedOre,
                                                materialKey,
                                                OreDepositFeature.liveSizeMultiplier(ore)));
                        return candidate == null ? List.of() : List.of(candidate);
                    });
        }
        ResourceLocation sourceBiomeId =
                OreDepositFeature.automaticSourceBiomeId(level, chunkX, chunkZ);
        List<OreGenerationWeights.SourceContext> selected =
                contexts.stream()
                        .filter(
                                context ->
                                        java.util.Objects.equals(sourceBiomeId, context.biomeId())
                                                && OreDepositFeature.predictsMaterialForChunk(
                                                        level,
                                                        chunkX,
                                                        chunkZ,
                                                        tier.index(),
                                                        materialKey,
                                                        context.biomeId()))
                        .toList();
        if (selected.isEmpty()) return Optional.empty();
        return Optional.of(
                () -> {
                    List<DepositCandidate> candidates = new ArrayList<>();
                    float sizeMultiplier = OreDepositFeature.liveSizeMultiplier(ore);
                    for (OreGenerationWeights.SourceContext context : selected) {
                        DepositCandidate candidate =
                                OreDepositFeature.createPlannedCandidate(
                                        level,
                                        chunkX,
                                        chunkZ,
                                        tier.index(),
                                        requestedOre,
                                        materialKey,
                                        sizeMultiplier,
                                        context.biomeId());
                        candidate =
                                OreDepositFeature.relocatePredictedCandidateToSourceBiome(
                                        level, candidate, context.biomeId(), context.targets());
                        // Keep worldgen's bedrock fitting before validating the relocated lens.
                        if (candidate != null) {
                            candidate =
                                    OreDepositFeature.fitCompactCandidate(
                                            level, tier.index(), context.biomeId(), candidate);
                        }
                        if (candidate != null) candidates.add(candidate);
                    }
                    return List.copyOf(candidates);
                });
    }

    @Override
    public DepositCandidate createCandidateForSourceChunk(
            ServerLevel level,
            int chunkX,
            int chunkZ,
            ResourceLocation oreId,
            String materialKey,
            float sizeMultiplier) {
        if (!DepositLayouts.isAnchorChunk(tier, chunkX, chunkZ)) {
            throw new IllegalArgumentException(
                    "Source chunk does not belong to the " + tier.serializedName() + " grid");
        }
        return OreDepositFeature.createPlannedCandidate(
                level, chunkX, chunkZ, tier.index(), oreId, materialKey, sizeMultiplier);
    }
}
