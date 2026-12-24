package dev.world.level.levelgen;

import dev.OresAndDrillsMod;
import dev.registry.ModAttachments;
import dev.registry.ModBlocks;
import dev.world.level.storage.FastSavedData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Waits for real terrain, not base noise columns or a list of known carvers. A pending body never
 * requests a chunk ticket or writes a partial slice at the edge of a decoration region.
 */
public final class PendingCompactDeposits extends FastSavedData {
    private static final String FILE_ID = OresAndDrillsMod.MOD_ID + "_intact_compact_deposits";
    private static final SavedData.Factory<PendingCompactDeposits> FACTORY =
            new SavedData.Factory<>(PendingCompactDeposits::new, PendingCompactDeposits::load);
    private static final int MAX_PROBES_PER_VISIT = 16;
    private static final int MAX_VISITS_PER_TICK = 8;
    private final Map<Long, Work> plans = new LinkedHashMap<>();
    private final Set<Long> ready = new LinkedHashSet<>();
    private final Map<Long, Set<Long>> waiting = new HashMap<>();

    record Request(
            OreDepositFeature.CompactPlan body,
            List<OreConfiguration.TargetBlockState> targets,
            boolean stoneFallback,
            ResourceLocation biome,
            int minY,
            int maxY,
            String ledgerKey,
            long ledgerCenter) {
        Request {
            targets = List.copyOf(targets);
        }

        long id() {
            return body.candidate().depositId();
        }
    }

    private static final class Work {
        final Request request;
        int offset;
        CompoundTag serialized;

        Work(Request request) {
            this.request = request;
        }
    }

    static synchronized PendingCompactDeposits get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, FILE_ID);
    }

    synchronized boolean enqueue(Request request) {
        if (plans.containsKey(request.id())) return false;
        plans.put(request.id(), new Work(request));
        ready.add(request.id());
        setDirty();
        return true;
    }

    /** A generated source can be waiting for neighboring chunks before committing the body. */
    synchronized LocatedDeposit nearestPending(
            BlockPos origin, ResourceLocation ore, OreDepositTier tier, int radius) {
        String material = OreUnifier.materialKeyFor(ore);
        long distance = (long) radius * radius;
        DepositCandidate nearest = null;
        for (Work work : plans.values()) {
            DepositCandidate candidate = work.request.body.candidate();
            if (candidate.tier() != tier
                    || (!ore.equals(candidate.oreId())
                            && (material.isEmpty()
                                    || !material.equals(
                                            OreUnifier.materialKeyFor(candidate.oreId())))))
                continue;
            long candidateDistance =
                    DepositLocator.horizontalDistanceSquared(origin, candidate.center());
            if (candidateDistance <= distance) {
                nearest = candidate;
                distance = candidateDistance;
            }
        }
        return nearest == null
                ? null
                : new LocatedDeposit(
                        nearest,
                        DepositLocateStatus.PENDING_PLACEMENT,
                        DepositLocator.floorDistance(distance),
                        0.0D);
    }

    public static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk)
            get(level).wake(event.getChunk().getPos().toLong());
    }

    private synchronized void wake(long chunk) {
        Set<Long> ids = waiting.remove(chunk);
        if (ids != null) ready.addAll(ids);
    }

    private synchronized Work next() {
        var iterator = ready.iterator();
        if (!iterator.hasNext()) return null;
        long id = iterator.next();
        iterator.remove();
        return plans.get(id);
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        for (ServerLevel level : event.getServer().getAllLevels()) {
            long deadline = System.nanoTime() + 2_500_000L;
            var queue = get(level);
            int visits = 0;
            while (visits++ < MAX_VISITS_PER_TICK && System.nanoTime() < deadline) {
                Work work = queue.next();
                if (work == null) break;
                queue.advance(level, work, deadline);
            }
        }
    }

    private void advance(ServerLevel level, Work work, long deadline) {
        Request request = work.request;
        ConfirmedDepositIndex index = ConfirmedDepositIndex.get(level);
        if (index.hasCompactDeposit(request.id())) {
            finish(request.id());
            return;
        }

        var offsets = IntactDepositOffsets.COMPACT;
        int probes = 0;
        var loaded = new HashMap<Long, LevelChunk>();
        var structures = new HashMap<Long, List<BoundingBox>>();
        while (work.offset < offsets.size()
                && probes++ < MAX_PROBES_PER_VISIT
                && System.nanoTime() < deadline) {
            var offset = offsets.get(work.offset);
            BlockPos center =
                    request.body.candidate().center().offset(offset.x(), offset.y(), offset.z());
            List<Cell> footprint;
            try {
                footprint = inspect(level, request, center, loaded, structures);
            } catch (MissingChunk missing) {
                synchronized (this) {
                    waiting.computeIfAbsent(missing.chunk, ignored -> new LinkedHashSet<>())
                            .add(request.id());
                }
                return;
            }
            if (footprint != null && place(level, request, center, footprint, loaded, index)) {
                if (request.ledgerKey != null)
                    DataDrivenDepositLedger.get(level)
                            .relocatePlaced(request.ledgerKey, request.ledgerCenter, center);
                finish(request.id());
                return;
            }
            work.offset++;
        }

        if (work.offset < offsets.size()) {
            synchronized (this) {
                ready.add(request.id());
            }
        } else {
            // The search tries all offsets before giving up, never discards at the first cavity.
            if (request.ledgerKey != null)
                DataDrivenDepositLedger.get(level)
                        .removeUnplaced(request.ledgerKey, request.ledgerCenter);
            OresAndDrillsMod.LOGGER.debug(
                    "No intact host within the relocation area for deposit {} at {}",
                    Long.toUnsignedString(request.id()),
                    request.body.candidate().center());
            finish(request.id());
        }
    }

    private record Cell(
            BlockPos pos, BlockState host, OreConfiguration.TargetBlockState target, int amount) {}

    private static List<Cell> inspect(
            ServerLevel level,
            Request request,
            BlockPos center,
            Map<Long, LevelChunk> loaded,
            Map<Long, List<BoundingBox>> structures) {
        if (center.getY() < request.minY || center.getY() > request.maxY) return null;
        if (!level.getWorldBorder().isWithinBounds(center)) return null;
        if (request.biome != null
                && !chunk(level, loaded, center)
                        .getNoiseBiome(center.getX() >> 2, center.getY() >> 2, center.getZ() >> 2)
                        .is(ResourceKey.create(Registries.BIOME, request.biome))) return null;

        var body = request.body;
        var result = new ArrayList<Cell>(body.cells().size());
        var counts = new HashMap<Long, Integer>();
        RandomSource random = RandomSource.create(0);
        for (int i = 0; i < body.cells().size(); i++) {
            var cell = body.cells().get(i);
            BlockPos pos = center.offset(cell.x(), cell.y(), cell.z());
            if (pos.getY() < level.getMinBuildHeight() + OreDepositFeature.BEDROCK_CLEARANCE
                    || pos.getY() >= level.getMaxBuildHeight()
                    || !level.getWorldBorder().isWithinBounds(pos)) return null;
            LevelChunk chunk = chunk(level, loaded, pos);
            if (!Boolean.TRUE.equals(
                    chunk.getExistingDataOrNull(ModAttachments.INTACT_ORE_TERRAIN))) return null;
            long key = chunk.getPos().toLong();
            BlockState host = chunk.getBlockState(pos);
            if (host.isAir()
                    || !host.getFluidState().isEmpty()
                    || host.hasBlockEntity()
                    || host.is(ModBlocks.ORE_DEPOSIT.get())
                    || host.is(ModBlocks.EXHAUSTED_ORE_DEPOSIT.get())) return null;
            random.setSeed(body.candidate().shapeSeed() ^ pos.asLong());
            var target =
                    OreDepositFeature.matchingTarget(
                            request.targets, host, random, request.stoneFallback);
            if (target == null) return null;
            if (structures
                    .computeIfAbsent(key, ignored -> structures(level, chunk, loaded))
                    .stream()
                    .anyMatch(box -> box.isInside(pos))) return null;
            var data = chunk.getExistingDataOrNull(ModAttachments.ORE_DEPOSITS);
            if (counts.merge(key, 1, Integer::sum) + (data == null ? 0 : data.size())
                    > CompactDepositGeometry.MAX_ORE_BLOCKS_PER_CHUNK
                            + OreDepositFeature.MAX_DEPOSIT_ENTRIES_PER_CHUNK) return null;
            result.add(new Cell(pos, host, target, body.amounts()[i]));
        }
        return result;
    }

    private static List<BoundingBox> structures(
            ServerLevel level, LevelChunk chunk, Map<Long, LevelChunk> loaded) {
        List<BoundingBox> boxes = new ArrayList<>();
        for (var entry : chunk.getAllReferences().entrySet()) {
            for (long key : entry.getValue()) {
                // A reference identifies a real structure. Check its pieces before using this host.
                var start = chunk(level, loaded, key).getStartForStructure(entry.getKey());
                if (start != null && start.isValid()) {
                    for (var piece : start.getPieces())
                        boxes.add(piece.getBoundingBox().inflatedBy(1));
                }
            }
        }
        return boxes;
    }

    private static LevelChunk chunk(ServerLevel level, Map<Long, LevelChunk> loaded, BlockPos pos) {
        return chunk(level, loaded, ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
    }

    private static LevelChunk chunk(ServerLevel level, Map<Long, LevelChunk> loaded, long key) {
        return loaded.computeIfAbsent(
                key,
                id -> {
                    LevelChunk result =
                            level.getChunkSource()
                                    .getChunkNow(ChunkPos.getX(id), ChunkPos.getZ(id));
                    if (result == null) throw new MissingChunk(id);
                    return result;
                });
    }

    private static boolean place(
            ServerLevel level,
            Request request,
            BlockPos center,
            List<Cell> cells,
            Map<Long, LevelChunk> loaded,
            ConfirmedDepositIndex index) {
        var palette = OreDepositPaletteData.get(level);
        var ores = new IdentityHashMap<Block, Integer>();
        var bases = new IdentityHashMap<Block, Integer>();
        var generated = new ArrayList<OreDepositData.GeneratedDeposit>(cells.size());
        var sections = new HashSet<Long>();
        var chunks = new HashSet<Long>();
        BlockPos locate = cells.getFirst().pos;
        for (Cell cell : cells) {
            int ore = ores.computeIfAbsent(cell.target.state.getBlock(), palette::oreIndex);
            int base = bases.computeIfAbsent(cell.host.getBlock(), palette::baseIndex);
            if (base < 0)
                base =
                        OreDepositStonePalette.nearestByMapColor(
                                level, cell.host.getMapColor(level, cell.pos).col);
            if (ore < 0 || base < 0) return false;
            generated.add(
                    new OreDepositData.GeneratedDeposit(
                            cell.pos,
                            base,
                            ore,
                            cell.amount,
                            request.body.candidate().tier().index()));
            chunks.add(ChunkPos.asLong(cell.pos.getX() >> 4, cell.pos.getZ() >> 4));
            sections.add(SectionPos.asLong(cell.pos));
            if (cell.pos.distSqr(center) < locate.distSqr(center)) locate = cell.pos;
        }

        BlockState deposit = ModBlocks.ORE_DEPOSIT.get().defaultBlockState();
        int written = 0;
        boolean committed = false;
        try {
            for (Cell cell : cells) {
                if (level.getBlockState(cell.pos) != cell.host) return false;
                if (!level.setBlock(cell.pos, deposit, Block.UPDATE_CLIENTS)) return false;
                written++;
            }
            OreDepositData.setGeneratedBatch(level, generated);
            index.confirmWhole(
                    request.body.candidate().withUndergroundCenter(center),
                    locate,
                    cells.size(),
                    sections.size(),
                    chunks);
            committed = true;
            for (long key : chunks) loaded.get(key).syncData(ModAttachments.ORE_DEPOSITS);
            return true;
        } finally {
            if (!committed)
                for (int i = written - 1; i >= 0; i--) {
                    Cell cell = cells.get(i);
                    OreDepositRemovalGuard.runAuthorized(
                            level,
                            cell.pos,
                            () -> level.setBlock(cell.pos, cell.host, Block.UPDATE_CLIENTS));
                }
        }
    }

    private synchronized void finish(long id) {
        plans.remove(id);
        setDirty();
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var entries = new ListTag();
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        for (Work work : plans.values()) {
            if (work.serialized != null) {
                entries.add(work.serialized);
                continue;
            }
            Request request = work.request;
            var row = new CompoundTag();
            row.put("Body", OreDepositFeature.saveCompactPlan(request.body, registries));
            row.put(
                    "Rules",
                    OreConfiguration.TargetBlockState.CODEC
                            .listOf()
                            .encodeStart(ops, request.targets)
                            .getOrThrow());
            row.putBoolean("Fallback", request.stoneFallback);
            if (request.biome != null) row.putString("Biome", request.biome.toString());
            row.putInt("MinY", request.minY);
            row.putInt("MaxY", request.maxY);
            if (request.ledgerKey != null) {
                row.putString("LedgerKey", request.ledgerKey);
                row.putLong("LedgerCenter", request.ledgerCenter);
            }
            work.serialized = row;
            entries.add(row);
        }
        tag.put("Pending", entries);
        return tag;
    }

    private static PendingCompactDeposits load(CompoundTag tag, HolderLookup.Provider registries) {
        var queue = new PendingCompactDeposits();
        var entries = tag.getList("Pending", Tag.TAG_COMPOUND);
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        for (int i = 0; i < entries.size(); i++) {
            var row = entries.getCompound(i);
            try {
                var body = OreDepositFeature.loadCompactPlan(row.getCompound("Body"), registries);
                var rules =
                        OreConfiguration.TargetBlockState.CODEC
                                .listOf()
                                .parse(ops, row.get("Rules"))
                                .getOrThrow();
                var request =
                        new Request(
                                body,
                                rules,
                                row.getBoolean("Fallback"),
                                row.contains("Biome")
                                        ? ResourceLocation.parse(row.getString("Biome"))
                                        : null,
                                row.getInt("MinY"),
                                row.getInt("MaxY"),
                                row.contains("LedgerKey") ? row.getString("LedgerKey") : null,
                                row.getLong("LedgerCenter"));
                var work = new Work(request);
                work.serialized = row;
                queue.plans.put(request.id(), work);
                // No chunk needs to be loaded just to resume a world. Rebuild the waiting queue.
                queue.ready.add(request.id());
            } catch (RuntimeException invalid) {
                OresAndDrillsMod.LOGGER.warn("Could not read one pending compact deposit", invalid);
            }
        }
        return queue;
    }

    private static final class MissingChunk extends RuntimeException {
        final long chunk;

        MissingChunk(long chunk) {
            super(null, null, false, false);
            this.chunk = chunk;
        }
    }
}
