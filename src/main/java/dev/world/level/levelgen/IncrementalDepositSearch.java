package dev.world.level.levelgen;

import dev.OresAndDrillsMod;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Semaphore;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Resumable form of {@link DepositLocator}. Live chunk checks stay on the server thread;
 * deterministic generator reads and saved chunk metadata can run asynchronously.
 */
public final class IncrementalDepositSearch {
    private static final int PREFETCH_CELLS = 4;
    private static final Semaphore FORECAST_SLOTS = new Semaphore(8);
    private final DepositTerrainValidator terrainValidator;
    private final ServerLevel level;
    private final BlockPos origin;
    private final ResourceLocation requestedOre;
    private final OreDepositTier requestedTier;
    private final int searchRadius;
    private final long searchRadiusSquared;
    private final boolean confirmedOnly;
    private final Set<Long> confirmedIds = new HashSet<>();
    private final Map<Long, CompletableFuture<Boolean>> decoratedChunks =
            new LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(
                        Map.Entry<Long, CompletableFuture<Boolean>> eldest) {
                    return size() > 2_048 && eldest.getValue().isDone();
                }
            };

    private boolean initialized;
    private boolean done;
    private ResourceLocation effectiveOre;
    private boolean dataDriven;

    /**
     * Automatic TINY/SMALL: confirmed from loaded chunk data, otherwise predicted from the attempt
     * stream.
     */
    private boolean sourceAttempts;

    private Map<String, Map<ResourceLocation, OreDepositFeature.Configuration>> predictionSources =
            Map.of();

    private double[] predictedCoverage = new double[0];
    private TierDepositResolver resolver;
    private DepositTierLayout layout;
    private int cellSizeBlocks;
    private int searchCenterCellX;
    private int searchCenterCellZ;
    private Set<Long> dataSearchCells = Set.of();
    private DataDrivenOreDepositBiomeModifier.AllowedBiomeSearch biomeSearch;
    private int cellSearchRadius;
    private int ring;
    private int cursor;
    private List<DataDrivenOreDepositBiomeModifier.PlannedDeposit> dataPlans = List.of();
    private List<DepositCandidate> candidates = List.of();

    private final ArrayDeque<CompletableFuture<List<DepositCandidate>>> cellForecasts =
            new ArrayDeque<>();
    private boolean automaticForecast;
    private volatile boolean closed;

    private int candidateIndex;
    private boolean cellActive;
    private CandidateWork candidateWork;
    private PendingCandidate pending;
    private LocatedDeposit best;
    private long cellsChecked;
    private long candidatesChecked;

    public IncrementalDepositSearch(
            DepositTerrainValidator terrainValidator,
            ServerLevel level,
            BlockPos origin,
            ResourceLocation requestedOre,
            OreDepositTier requestedTier,
            int searchRadius) {
        this(terrainValidator, level, origin, requestedOre, requestedTier, searchRadius, false);
    }

    public IncrementalDepositSearch(
            DepositTerrainValidator terrainValidator,
            ServerLevel level,
            BlockPos origin,
            ResourceLocation requestedOre,
            OreDepositTier requestedTier,
            int searchRadius,
            boolean confirmedOnly) {
        this.confirmedOnly = confirmedOnly;
        this.terrainValidator = terrainValidator;
        this.level = level;
        this.origin = origin.immutable();
        this.requestedOre = requestedOre;
        this.requestedTier = requestedTier;
        this.searchRadius = searchRadius;
        this.searchRadiusSquared = (long) searchRadius * searchRadius;
    }

    /** Advances until either the time/operation budget is spent or this tier is complete. */
    public void advance(long deadlineNanos, int maximumOperations) {
        if (done || maximumOperations < 1) return;
        int operations = 0;
        if (!initialized) {
            initialize();
            operations++;
            if (done || best != null) {
                done = true;
                return;
            }
        }
        if (!done && biomeSearch != null) {
            biomeSearch.advance(deadlineNanos, maximumOperations * 4);
            if (!biomeSearch.isDone()) return;
            finishDataDrivenInitialization(biomeSearch.result());
            biomeSearch = null;
            operations++;
        }
        while (!done && operations < maximumOperations && System.nanoTime() < deadlineNanos) {
            if (pending != null) {
                if (!pending.decorated().isDone() || !pending.validation().isDone()) return;
                finishPending();
                operations++;
                continue;
            }
            if (candidateWork != null) {
                int slice = Math.min(8, maximumOperations - operations);
                advanceCandidateWork(deadlineNanos, slice);
                operations += slice;
                continue;
            }
            if (cellActive && candidateIndex < candidates.size()) {
                processCandidate(candidateIndex++);
                candidatesChecked++;
                operations++;
                continue;
            }
            if (cellActive) {
                finishCell();
                continue;
            }
            if (ring > cellSearchRadius) {
                done = true;
                continue;
            }
            if (!prepareCell()) return;
            if (cellActive) cellsChecked++;
            operations++;
        }
    }

    /** True when another server-thread slice cannot make progress until a read completes. */
    public boolean waitingOnWorker() {
        if (pending != null && (!pending.decorated().isDone() || !pending.validation().isDone())) {
            return true;
        }
        if (!automaticForecast || cellActive) return false;
        var head = cellForecasts.peekFirst();
        return head == null ? FORECAST_SLOTS.availablePermits() == 0 : !head.isDone();
    }

    /** Stop speculative work once its command has returned or been cancelled. */
    public void close() {
        closed = true;
        cellForecasts.clear();
    }

    public boolean isDone() {
        return done;
    }

    public Optional<LocatedDeposit> result() {
        if (!done) throw new IllegalStateException("Locate search has not completed");
        return Optional.ofNullable(best);
    }

    /** Best fully validated result encountered so far, for first-match navigator searches. */
    public Optional<LocatedDeposit> currentResult() {
        return Optional.ofNullable(best);
    }

    public long cellsChecked() {
        return cellsChecked;
    }

    public long candidatesChecked() {
        return candidatesChecked;
    }

    private void initialize() {
        initialized = true;
        if (requestedOre == null || requestedTier == null) {
            done = true;
            return;
        }
        Block requestedBlock = BuiltInRegistries.BLOCK.get(requestedOre);
        Block unifiedBlock =
                requestedBlock == null
                        ? null
                        : OreUnifier.canonicalMaterialBlockFor(requestedBlock)
                                .orElse(requestedBlock);
        effectiveOre =
                unifiedBlock == null ? requestedOre : BuiltInRegistries.BLOCK.getKey(unifiedBlock);
        if (!DepositLocator.sizeAllows(requestedOre, requestedTier)) {
            done = true;
            return;
        }
        for (ConfirmedDeposit deposit :
                ConfirmedDepositIndex.get(level)
                        .recordsWithin(origin, searchRadius, effectiveOre, requestedTier)) {
            confirmedIds.add(deposit.depositId());
            long distanceSquared =
                    DepositLocator.horizontalDistanceSquared(origin, deposit.center());
            if (distanceSquared <= searchRadiusSquared) {
                best =
                        DepositLocator.nearer(
                                origin,
                                best,
                                new LocatedDeposit(
                                        DepositLocator.confirmedCandidate(deposit),
                                        DepositLocateStatus.CONFIRMED,
                                        DepositLocator.floorDistance(distanceSquared),
                                        1.0D));
            }
        }

        if (best != null) return;

        if (!confirmedOnly && requestedTier.index() >= OreDepositFeature.TIER_MEDIUM) {
            best =
                    PendingCompactDeposits.get(level)
                            .nearestPending(origin, effectiveOre, requestedTier, searchRadius);
            if (best != null) return;
        }

        if (confirmedOnly) {
            // In unexplored terrain, cave-mod geometry and the relocation are not yet known.
            // Compact deposits are indexed after placement, not at their planned source.
            if (requestedTier.index() >= OreDepositFeature.TIER_MEDIUM) {
                done = true;
                return;
            }
            // Small deposits do not use a persistent world-size index. Read actual ore blocks
            // in nearby loaded chunks without causing Minecraft to generate or load terrain.
            sourceAttempts = true;
            layout = DepositLayouts.forTier(requestedTier);
            cellSizeBlocks = layout.cellSizeBlocks();
            searchCenterCellX = Math.floorDiv(origin.getX(), cellSizeBlocks);
            searchCenterCellZ = Math.floorDiv(origin.getZ(), cellSizeBlocks);
            int loadedReach = (level.getServer().getPlayerList().getViewDistance() + 2) * 16;
            cellSearchRadius =
                    Mth.ceil(Math.min(searchRadius, loadedReach) / (double) cellSizeBlocks);
            return;
        }

        dataDriven =
                requestedBlock != null
                        && DataDrivenOreDepositBiomeModifier.explicitlyConfigured(
                                level, requestedBlock);
        sourceAttempts = SmallDepositLocate.usesSourceAttempts(requestedTier, dataDriven);
        automaticForecast = !dataDriven && requestedTier.index() >= OreDepositFeature.TIER_MEDIUM;
        if (sourceAttempts) {
            Block ore = BuiltInRegistries.BLOCK.get(effectiveOre);
            String material =
                    ore == null ? effectiveOre.toString() : OreUnifier.materialKeyFor(ore);
            predictionSources = SmallDepositAttemptPlanner.predictionSources(level, material);
        }

        resolver = DepositResolvers.forTier(requestedTier);
        layout = resolver.layout();
        cellSizeBlocks = layout.cellSizeBlocks();
        searchCenterCellX = Math.floorDiv(origin.getX(), cellSizeBlocks);
        searchCenterCellZ = Math.floorDiv(origin.getZ(), cellSizeBlocks);
        if (dataDriven) {
            biomeSearch =
                    DataDrivenOreDepositBiomeModifier.beginClosestAllowedBiomeSearch(
                            level, origin, requestedBlock, requestedTier, searchRadius);
            return;
        }
        cellSearchRadius =
                Mth.ceil((searchRadius + layout.maximumRadius()) / (double) cellSizeBlocks);
    }

    private void finishDataDrivenInitialization(BlockPos nearestAllowedBiome) {
        if (nearestAllowedBiome == null) {
            done = true;
            return;
        }
        int biomeCellX = Math.floorDiv(nearestAllowedBiome.getX(), cellSizeBlocks);
        int biomeCellZ = Math.floorDiv(nearestAllowedBiome.getZ(), cellSizeBlocks);
        searchCenterCellX = biomeCellX;
        searchCenterCellZ = biomeCellZ;
        Set<Long> nearbyCells = new HashSet<>();
        for (int offsetX = -2; offsetX <= 2; offsetX++) {
            for (int offsetZ = -2; offsetZ <= 2; offsetZ++) {
                nearbyCells.add(ChunkPos.asLong(biomeCellX + offsetX, biomeCellZ + offsetZ));
            }
        }
        dataSearchCells = Set.copyOf(nearbyCells);
        cellSearchRadius = 2;
    }

    private boolean prepareCell() {
        int perimeter = ring == 0 ? 1 : ring * 8;
        if (cursor >= perimeter) {
            ring++;
            cursor = 0;
            if (ring > cellSearchRadius
                    || best != null
                            && DepositLocator.nextRingCannotBeat(
                                    ring,
                                    cellSizeBlocks,
                                    layout.maximumRadius(),
                                    origin,
                                    best.candidate().center())) {
                done = true;
                return true;
            }
        }
        long offset = DepositLocator.ringOffset(ring, cursor);
        int cellX = searchCenterCellX + (int) (offset >> 32);
        int cellZ = searchCenterCellZ + (int) offset;
        if (sourceAttempts) {
            prepareSourceAttemptCell(cellX, cellZ);
        } else if (dataDriven && !dataSearchCells.contains(ChunkPos.asLong(cellX, cellZ))) {
            dataPlans = List.of();
            candidates = List.of();
        } else if (dataDriven) {
            dataPlans =
                    DataDrivenOreDepositBiomeModifier.plansForCell(
                            level, cellX, cellZ, requestedOre, requestedTier);
            candidates =
                    dataPlans.stream()
                            .map(DataDrivenOreDepositBiomeModifier.PlannedDeposit::candidate)
                            .toList();
        } else if (automaticForecast) {
            prefetchCells();
            var head = cellForecasts.peekFirst();
            if (head == null || !head.isDone()) return false;
            candidates = cellForecasts.removeFirst().join();
        } else {
            candidates = List.of();
        }
        candidateIndex = 0;
        cellActive = true;
        return true;
    }

    private void prefetchCells() {
        int aheadRing = ring;
        int aheadCursor = cursor + cellForecasts.size();
        while (cellForecasts.size() < PREFETCH_CELLS) {
            while (aheadCursor >= (aheadRing == 0 ? 1 : aheadRing * 8)) {
                aheadCursor -= aheadRing == 0 ? 1 : aheadRing * 8;
                aheadRing++;
            }
            if (aheadRing > cellSearchRadius) return;
            long offset = DepositLocator.ringOffset(aheadRing, aheadCursor);
            int x = searchCenterCellX + (int) (offset >> 32);
            int z = searchCenterCellZ + (int) offset;
            var forecast = forecastCell(x, z);
            if (forecast == null) return;
            cellForecasts.addLast(forecast);
            aheadCursor++;
        }
    }

    /**
     * Only the head of the window may publish candidates, regardless of worker completion order.
     */
    private CompletableFuture<List<DepositCandidate>> forecastCell(int cellX, int cellZ) {
        if (!FORECAST_SLOTS.tryAcquire()) return null;

        return CompletableFuture.supplyAsync(
                        () ->
                                closed
                                        ? List.<DepositCandidate>of()
                                        : resolver.getCandidatesForCell(
                                                level, cellX, cellZ, effectiveOre),
                        Util.backgroundExecutor())
                .exceptionally(
                        failure -> {
                            OresAndDrillsMod.LOGGER.debug(
                                    "Could not resolve ore-deposit cell [{}, {}] in {}",
                                    cellX,
                                    cellZ,
                                    level.dimension().location(),
                                    failure);
                            return List.of();
                        })
                .whenComplete((unused, failure) -> FORECAST_SLOTS.release());
    }

    private void prepareSourceAttemptCell(int cellX, int cellZ) {
        dataPlans = List.of();
        List<DepositCandidate> predicted = new java.util.ArrayList<>();
        List<Double> coverage = new java.util.ArrayList<>();
        int size = layout.cellSizeChunks();
        for (int dx = 0; dx < size; dx++) {
            for (int dz = 0; dz < size; dz++) {
                int chunkX = cellX * size + dx;
                int chunkZ = cellZ * size + dz;
                if (SmallDepositLocate.isLoaded(level, chunkX, chunkZ)) {
                    LocatedDeposit confirmed =
                            SmallDepositLocate.confirmedInLoadedChunk(
                                    level, chunkX, chunkZ, effectiveOre, requestedTier, origin);
                    if (confirmed != null
                            && DepositLocator.horizontalDistanceSquared(
                                            origin, confirmed.candidate().center())
                                    <= searchRadiusSquared) {
                        best = DepositLocator.nearer(origin, best, confirmed);
                    }
                } else if (!confirmedOnly) {
                    for (SmallDepositAttemptPlanner.Prediction prediction :
                            SmallDepositAttemptPlanner.predict(
                                    level,
                                    chunkX,
                                    chunkZ,
                                    effectiveOre,
                                    requestedTier,
                                    predictionSources)) {
                        predicted.add(prediction.candidate());
                        coverage.add(prediction.hostCoverage());
                    }
                }
            }
        }
        candidates = List.copyOf(predicted);
        predictedCoverage = coverage.stream().mapToDouble(Double::doubleValue).toArray();
    }

    /** A predicted candidate is reported only while its source chunk has not been decorated yet. */
    private void processSourceAttemptPrediction(int index) {
        DepositCandidate candidate = candidates.get(index);
        long distanceSquared = DepositLocator.horizontalDistanceSquared(origin, candidate.center());
        if (distanceSquared > searchRadiusSquared
                || best != null
                        && distanceSquared
                                >= DepositLocator.horizontalDistanceSquared(
                                        origin, best.candidate().center())) {
            return;
        }
        startPending(
                candidate,
                candidate,
                distanceSquared,
                SmallDepositLocate.predictedValidation(predictedCoverage[index]));
    }

    private void finishCell() {
        cellActive = false;
        candidates = List.of();
        dataPlans = List.of();
        cursor++;
    }

    private void processCandidate(int index) {
        if (sourceAttempts) {
            processSourceAttemptPrediction(index);
            return;
        }
        DepositCandidate candidate = candidates.get(index);
        DataDrivenOreDepositBiomeModifier.PlannedDeposit dataPlan =
                dataDriven ? dataPlans.get(index) : null;
        if (requestedTier.index() >= OreDepositFeature.TIER_MEDIUM && dataPlan != null) {
            // Forced deposits have ledger-selected positions. Only their queued or confirmed
            // records identify a real deposit. Ordinary compact rules use the fitted seed body.
            if (dataPlan.forced()) return;
            candidate =
                    OreDepositFeature.fitCompactCandidate(
                            level, requestedTier.index(), dataPlan.biomeId(), candidate);
            if (candidate == null) return;
        }
        ChunkPos decorationChunk =
                requestedTier.index() >= OreDepositFeature.TIER_MEDIUM
                        ? new ChunkPos(candidate.center())
                        : new ChunkPos(candidate.sourceChunkX(), candidate.sourceChunkZ());
        if (confirmedIds.contains(candidate.depositId())
                || !candidate.oreId().equals(effectiveOre)
                || candidate.tier() != requestedTier
                || level.getChunkSource().getChunkNow(decorationChunk.x, decorationChunk.z) != null
                || dataPlan != null
                        && requestedTier.index() < OreDepositFeature.TIER_MEDIUM
                        && dataPlan.placement() == OreDepositFeature.PlacementMode.CAVE_WALL) {
            return;
        }

        if (requestedTier.index() >= OreDepositFeature.TIER_MEDIUM) {
            long distanceSquared =
                    DepositLocator.horizontalDistanceSquared(origin, candidate.center());
            if (distanceSquared <= searchRadiusSquared
                    && (best == null
                            || distanceSquared
                                    < DepositLocator.horizontalDistanceSquared(
                                            origin, best.candidate().center()))) {
                startPending(candidate, candidate, distanceSquared, null);
            }
            return;
        }

        Predicate<BlockPos> dataWriteBounds =
                dataPlan == null
                        ? ignored -> true
                        : DepositLocator.dataDrivenWriteBounds(candidate);
        BiPredicate<BlockPos, net.minecraft.world.level.block.state.BlockState>
                predictedReplacement =
                        dataPlan == null
                                ? (ignoredPos, ignoredState) -> false
                                : dataPlan.predictedReplacement(level);
        DepositTerrainValidator.RelocationSearch relocation =
                dataPlan != null
                        ? terrainValidator.beginRelocation(
                                level, candidate, predictedReplacement, dataWriteBounds)
                        : terrainValidator.beginUndergroundFallback(level, candidate);
        candidateWork =
                new CandidateWork(
                        candidate,
                        relocation,
                        predictedReplacement,
                        dataWriteBounds,
                        dataPlan != null);
    }

    private void advanceCandidateWork(long deadlineNanos, int maximumOperations) {
        CandidateWork work = candidateWork;
        if (!work.relocation.isDone()) {
            work.relocation.advance(deadlineNanos, maximumOperations);
            if (!work.relocation.isDone() || System.nanoTime() >= deadlineNanos) return;
        }
        if (work.validation == null) {
            work.locatedCandidate = work.relocation.result();
            if (work.locatedCandidate == null) {
                candidateWork = null;
                return;
            }
            work.distanceSquared =
                    DepositLocator.horizontalDistanceSquared(
                            origin, work.locatedCandidate.center());
            if (work.distanceSquared > searchRadiusSquared
                    || best != null
                            && work.distanceSquared
                                    >= DepositLocator.horizontalDistanceSquared(
                                            origin, best.candidate().center())) {
                candidateWork = null;
                return;
            }
            if (!work.dataDriven) {
                // Automatic MEDIUM/LARGE: selecting the lens body for sampling and building the
                // worldgen plan each take hundreds of milliseconds for a LARGE lens, so both run
                // beside worldgen, off the server thread.
                candidateWork = null;
                startPending(
                        work.sourceCandidate, work.locatedCandidate, work.distanceSquared, null);
                return;
            }
            work.validation =
                    terrainValidator.beginValidationMatching(
                            level,
                            work.locatedCandidate,
                            layout,
                            work.predictedReplacement,
                            work.writeBounds);
        }
        work.validation.advance(deadlineNanos, maximumOperations);
        if (!work.validation.isDone()) return;

        candidateWork = null;
        ValidationResult validation = work.validation.result();
        if (!validation.viable()) return;
        startPending(work.sourceCandidate, work.locatedCandidate, work.distanceSquared, validation);
    }

    /**
     * Waits for the saved chunk status and, without a {@code knownValidation}, for the automatic
     * MEDIUM/LARGE body that generation will enqueue. Base-terrain coverage is informational,
     * because the complete body may be translated after decoration.
     */
    private void startPending(
            DepositCandidate sourceCandidate,
            DepositCandidate located,
            long distanceSquared,
            ValidationResult knownValidation) {
        ChunkPos decorationChunk =
                requestedTier.index() >= OreDepositFeature.TIER_MEDIUM
                        ? new ChunkPos(sourceCandidate.center())
                        : new ChunkPos(
                                sourceCandidate.sourceChunkX(), sourceCandidate.sourceChunkZ());
        long chunkKey = decorationChunk.toLong();
        CompletableFuture<Boolean> decorated =
                decoratedChunks.computeIfAbsent(
                        chunkKey,
                        ignored ->
                                inspectDecoratedChunk(
                                        level.getChunkSource().chunkScanner(),
                                        decorationChunk.x,
                                        decorationChunk.z));
        CompletableFuture<ValidationResult> validation =
                knownValidation != null
                        ? CompletableFuture.completedFuture(knownValidation)
                        : decorated
                                .thenApplyAsync(
                                        alreadyDecorated -> {
                                            if (closed
                                                    || alreadyDecorated
                                                    || !OreDepositFeature.compactCandidateGenerates(
                                                            level, located)) return null;
                                            return terrainValidator.validate(
                                                    level, located, layout);
                                        },
                                        Util.backgroundExecutor())
                                .exceptionally(
                                        failure -> {
                                            OresAndDrillsMod.LOGGER.debug(
                                                    "Could not plan ore-deposit candidate {} in {}",
                                                    located.depositId(),
                                                    level.dimension().location(),
                                                    failure);
                                            return null;
                                        });
        pending = new PendingCandidate(located, distanceSquared, decorated, validation);
        if (decorated.isDone() && validation.isDone()) finishPending();
    }

    private CompletableFuture<Boolean> inspectDecoratedChunk(
            net.minecraft.world.level.chunk.storage.ChunkScanAccess scanner,
            int chunkX,
            int chunkZ) {
        CollectFields visitor = new CollectFields(new FieldSelector(StringTag.TYPE, "Status"));
        return scanner.scanChunk(new ChunkPos(chunkX, chunkZ), visitor)
                .handle(
                        (ignored, failure) -> {
                            if (failure != null) {
                                OresAndDrillsMod.LOGGER.debug(
                                        "Could not inspect saved status of ore-deposit source chunk"
                                                + " [{}, {}] in {}",
                                        chunkX,
                                        chunkZ,
                                        level.dimension().location(),
                                        failure);
                                return false;
                            }
                            if (!(visitor.getResult() instanceof CompoundTag root)) return false;
                            ChunkStatus status = ChunkStatus.byName(root.getString("Status"));
                            return status != null && status.isOrAfter(ChunkStatus.FEATURES);
                        });
    }

    private void finishPending() {
        PendingCandidate completed = pending;
        pending = null;
        ValidationResult validation = completed.validation().join();
        if (completed.decorated().join() || validation == null) return;
        LocatedDeposit located =
                new LocatedDeposit(
                        completed.candidate(),
                        DepositLocateStatus.SEED_PREDICTED,
                        DepositLocator.floorDistance(completed.distanceSquared()),
                        validation.stoneCoverage());
        best = DepositLocator.nearer(origin, best, located);
    }

    private record PendingCandidate(
            DepositCandidate candidate,
            long distanceSquared,
            CompletableFuture<Boolean> decorated,
            /** Completes with {@code null} when the candidate is rejected. */
            CompletableFuture<ValidationResult> validation) {}

    private static final class CandidateWork {
        private final DepositCandidate sourceCandidate;
        private final DepositTerrainValidator.RelocationSearch relocation;
        private final BiPredicate<BlockPos, net.minecraft.world.level.block.state.BlockState>
                predictedReplacement;
        private final Predicate<BlockPos> writeBounds;
        private final boolean dataDriven;
        private DepositCandidate locatedCandidate;
        private DepositTerrainValidator.ValidationSearch validation;
        private long distanceSquared;

        private CandidateWork(
                DepositCandidate sourceCandidate,
                DepositTerrainValidator.RelocationSearch relocation,
                BiPredicate<BlockPos, net.minecraft.world.level.block.state.BlockState>
                        predictedReplacement,
                Predicate<BlockPos> writeBounds,
                boolean dataDriven) {
            this.sourceCandidate = sourceCandidate;
            this.relocation = relocation;
            this.predictedReplacement = predictedReplacement;
            this.writeBounds = writeBounds;
            this.dataDriven = dataDriven;
        }
    }
}
