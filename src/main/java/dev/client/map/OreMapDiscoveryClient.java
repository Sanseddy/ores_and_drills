package dev.client.map;

import dev.OresAndDrillsMod;
import dev.network.OreDepositDiscoveryRequestPayload;
import dev.registry.ModBlocks;
import dev.world.level.levelgen.OreDepositData;
import dev.world.level.levelgen.OreDepositTier;
import it.unimi.dsi.fastutil.shorts.ShortArrayList;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Observes exposed deposits and seismic equipment inside the actual rendered view. */
@EventBusSubscriber(modid = OresAndDrillsMod.MOD_ID, value = Dist.CLIENT)
public final class OreMapDiscoveryClient {
    // Stay inside the server's discovery distance; retain the authoritative server check.
    private static final double SIGHT_DISTANCE = 64.0D;
    private static final int SECTION_RADIUS = (int) SIGHT_DISTANCE / 16;
    private static final int UPDATE_AFTER = 20;
    private static final int MAX_SECTION_CHECKS = 112;
    private static final int MAX_SECTION_SCANS = 8;
    private static final int MAX_CANDIDATE_CHECKS = 512;
    private static final int MAX_OCCLUSION_TESTS = 24;
    private static final int REPORT_COOLDOWN_TICKS = 40;

    private record Offset(int x, int y, int z) {}

    private record IndexedSection(LevelChunkSection section, int checkedAt, ShortArrayList cells) {}

    private static final List<Offset> OFFSETS = offsets();
    private static final Map<SectionPos, IndexedSection> INDEX = new HashMap<>();
    private static final Map<Long, Integer> LAST_REPORT_TICK = new HashMap<>();
    private static final List<BlockPos> CANDIDATES = new ArrayList<>(MAX_CANDIDATE_CHECKS);
    private static final List<Map.Entry<SectionPos, IndexedSection>> VISIBLE_SECTIONS =
            new ArrayList<>();
    private static final double[][] SAMPLES = {
        {0.5, 0.5, 0.5},
        {0.08, 0.5, 0.5},
        {0.92, 0.5, 0.5},
        {0.5, 0.08, 0.5},
        {0.5, 0.92, 0.5},
        {0.5, 0.5, 0.08},
        {0.5, 0.5, 0.92}
    };
    private static ClientLevel lastLevel;
    private static SectionPos lastOrigin;
    private static int ticks;
    private static int renderedAt = -1;
    private static int nextSection;
    private static int nextCandidate;
    private static int lastRequest = -2;

    private OreMapDiscoveryClient() {}

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (lastLevel != mc.level) {
            INDEX.clear();
            CANDIDATES.clear();
            VISIBLE_SECTIONS.clear();
            LAST_REPORT_TICK.clear();
            lastOrigin = null;
            nextSection = nextCandidate = 0;
            lastLevel = mc.level;
        }
        ticks++;
        if (mc.level == null || mc.player == null || mc.player.isSpectator()) return;
        if (LAST_REPORT_TICK.size() > 512) {
            LAST_REPORT_TICK.values().removeIf(tick -> ticks - tick >= REPORT_COOLDOWN_TICKS);
        }
        // Keep discovery by walking on a deposit, even if it is below the view.
        if (ticks % 4 == 0) {
            reportIfDeposit(
                    mc.level,
                    BlockPos.containing(
                            mc.player.getX(),
                            mc.player.getBoundingBox().minY - 0.05D,
                            mc.player.getZ()));
        }
    }

    @SubscribeEvent
    public static void observeFrame(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || renderedAt == ticks)
            return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        var camera = event.getCamera();
        if (level == null
                || level != lastLevel
                || mc.player == null
                || mc.player.isSpectator()
                || mc.screen != null
                || camera.getEntity() != mc.player) return;
        renderedAt = ticks;

        Vec3 eye = camera.getPosition();
        // The culling frustum can be expanded for near-camera chunks. Use current render matrices
        // instead, so the viewport follows FOV, aspect ratio, scope and third-person camera.
        Frustum view = new Frustum(event.getModelViewMatrix(), event.getProjectionMatrix());
        view.prepare(eye.x, eye.y, eye.z);
        SectionPos origin = SectionPos.of(camera.getBlockPosition());
        if (!origin.equals(lastOrigin)) {
            INDEX.keySet()
                    .removeIf(
                            s ->
                                    Math.abs(s.x() - origin.x()) > SECTION_RADIUS
                                            || Math.abs(s.y() - origin.y()) > SECTION_RADIUS
                                            || Math.abs(s.z() - origin.z()) > SECTION_RADIUS);
            lastOrigin = origin;
            nextSection = 0;
        }
        refreshSections(level, view, origin);
        collectCandidates(view, eye);
        if (CANDIDATES.isEmpty()) return;
        int tested = 0;
        var dimension = level.dimension().location();
        var player = mc.player.getUUID();
        for (BlockPos pos : CANDIDATES) {
            if (tested >= MAX_OCCLUSION_TESTS) break;
            if (!level.hasChunkAt(pos)) continue;
            BlockState state = level.getBlockState(pos);
            boolean deposit = state.is(ModBlocks.ORE_DEPOSIT.get());
            SeismicMapPoint machine = null;
            if (deposit) {
                if (ticks - lastRequest < 2 || !mayReportDeposit(level, pos, dimension)) continue;
            } else {
                machine = OreMapMarkers.unseenMachine(player, level, pos, state);
                if (machine == null) continue;
            }
            tested++;
            // Ore requests are still constrained to the player's eye by the server, not a detached
            // camera.
            boolean visible = canSee(level, camera, view, eye, pos, state);
            if (!visible) continue;
            if (deposit) reportDeposit(pos);
            else OreMapMarkers.observeMachine(machine);
        }
    }

    private static void refreshSections(ClientLevel level, Frustum view, SectionPos origin) {
        int scanned = 0;
        for (int i = 0; i < MAX_SECTION_CHECKS && scanned < MAX_SECTION_SCANS; i++) {
            if (nextSection >= OFFSETS.size()) nextSection = 0;
            Offset o = OFFSETS.get(nextSection++);
            SectionPos pos =
                    SectionPos.of(origin.x() + o.x(), origin.y() + o.y(), origin.z() + o.z());
            int sectionY = pos.y();
            if (sectionY < level.getMinSection()
                    || sectionY >= level.getMaxSection()
                    || !inView(view, pos)) continue;
            var chunk = level.getChunkSource().getChunk(pos.x(), pos.z(), ChunkStatus.FULL, false);
            if (chunk == null) {
                INDEX.remove(pos);
                continue;
            }
            var section = chunk.getSection(level.getSectionIndexFromSectionY(sectionY));
            var prior = INDEX.get(pos);
            if (prior != null
                    && prior.section() == section
                    && ticks - prior.checkedAt() < UPDATE_AFTER) continue;
            var cells = new ShortArrayList();
            if (!section.hasOnlyAir() && section.maybeHas(OreMapDiscoveryClient::candidate)) {
                scanned++;
                for (int y = 0; y < 16; y++)
                    for (int z = 0; z < 16; z++)
                        for (int x = 0; x < 16; x++) {
                            if (candidate(section.getBlockState(x, y, z))) {
                                cells.add((short) (x | (z << 4) | (y << 8)));
                            }
                        }
            }
            INDEX.put(pos, new IndexedSection(section, ticks, cells));
        }
    }

    private static void collectCandidates(Frustum view, Vec3 eye) {
        CANDIDATES.clear();
        VISIBLE_SECTIONS.clear();
        // Keep only section references, not every ore block on screen. Cap cell iteration before
        // allocating positions or testing occlusion, including in an artificially ore-dense world.
        int total = 0;
        for (var entry : INDEX.entrySet()) {
            int size = entry.getValue().cells().size();
            if (size == 0 || !inView(view, entry.getKey())) continue;
            total += size;
            VISIBLE_SECTIONS.add(entry);
        }
        if (total == 0) return;
        nextCandidate %= total;
        int section = 0;
        int skip = nextCandidate;
        while (skip >= VISIBLE_SECTIONS.get(section).getValue().cells().size()) {
            skip -= VISIBLE_SECTIONS.get(section++).getValue().cells().size();
        }
        int limit = Math.min(total, MAX_CANDIDATE_CHECKS);
        for (int i = 0; i < limit; i++) {
            var entry = VISIBLE_SECTIONS.get(section);
            var cells = entry.getValue().cells();
            SectionPos s = entry.getKey();
            int local = cells.getShort(skip++);
            if (skip == cells.size()) {
                skip = 0;
                section = (section + 1) % VISIBLE_SECTIONS.size();
            }
            int x = (s.x() << 4) + (local & 15);
            int y = (s.y() << 4) + ((local >>> 8) & 15);
            int z = (s.z() << 4) + ((local >>> 4) & 15);
            if (eye.distanceToSqr(x + 0.5D, y + 0.5D, z + 0.5D) <= SIGHT_DISTANCE * SIGHT_DISTANCE
                    && view.isVisible(new AABB(x, y, z, x + 1, y + 1, z + 1))) {
                CANDIDATES.add(new BlockPos(x, y, z));
            }
        }
        // Advance by less than a full window: the sight-ray budget may have skipped some
        // candidates.
        nextCandidate = (nextCandidate + Math.min(limit, MAX_OCCLUSION_TESTS)) % total;
    }

    private static boolean inView(Frustum view, SectionPos s) {
        int x = s.x() << 4, y = s.y() << 4, z = s.z() << 4;
        return view.isVisible(new AABB(x, y, z, x + 16, y + 16, z + 16));
    }

    private static boolean candidate(BlockState state) {
        return state.is(ModBlocks.ORE_DEPOSIT.get())
                || state.is(ModBlocks.SEISMIC_STATION.get())
                || state.is(ModBlocks.SEISMIC_STATION_PART.get())
                || state.is(ModBlocks.EXPLORATION_DRILL.get())
                || state.is(ModBlocks.EXPLORATION_DRILL_PART.get())
                || state.is(ModBlocks.GEOPHONE.get());
    }

    private static boolean canSee(
            ClientLevel level,
            Camera camera,
            Frustum view,
            Vec3 eye,
            BlockPos pos,
            BlockState state) {
        var shape = state.getShape(level, pos);
        if (shape.isEmpty()) return false;
        AABB bounds = shape.bounds().move(pos);
        for (double[] uvw : SAMPLES) {
            double x = bounds.minX + bounds.getXsize() * uvw[0];
            double y = bounds.minY + bounds.getYsize() * uvw[1];
            double z = bounds.minZ + bounds.getZsize() * uvw[2];
            if (!sampleInView(view, x, y, z)) continue;
            var hit =
                    level.clip(
                            new ClipContext(
                                    eye,
                                    new Vec3(x, y, z),
                                    ClipContext.Block.OUTLINE,
                                    ClipContext.Fluid.NONE,
                                    camera.getEntity()));
            if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)) return true;
        }
        return false;
    }

    static boolean sampleInView(Frustum view, double x, double y, double z) {
        return view.isVisible(
                new AABB(x - 0.001, y - 0.001, z - 0.001, x + 0.001, y + 0.001, z + 0.001));
    }

    private static List<Offset> offsets() {
        var offsets = new ArrayList<Offset>();
        for (int x = -SECTION_RADIUS; x <= SECTION_RADIUS; x++) {
            for (int y = -SECTION_RADIUS; y <= SECTION_RADIUS; y++) {
                for (int z = -SECTION_RADIUS; z <= SECTION_RADIUS; z++)
                    offsets.add(new Offset(x, y, z));
            }
        }
        offsets.sort(Comparator.comparingInt(o -> o.x() * o.x() + o.y() * o.y() + o.z() * o.z()));
        return List.copyOf(offsets);
    }

    private static boolean mayReportDeposit(
            ClientLevel level, BlockPos pos, ResourceLocation dimension) {
        return ticks - LAST_REPORT_TICK.getOrDefault(pos.asLong(), Integer.MIN_VALUE / 2)
                        >= REPORT_COOLDOWN_TICKS
                && OreDepositData.readTierAt(level, pos) >= OreDepositTier.MEDIUM.index()
                && !OreMapMarkers.isCharted(dimension, pos);
    }

    private static void reportIfDeposit(ClientLevel level, BlockPos pos) {
        if (ticks - lastRequest >= 2
                && level.getBlockState(pos).is(ModBlocks.ORE_DEPOSIT.get())
                && mayReportDeposit(level, pos, level.dimension().location())) reportDeposit(pos);
    }

    private static void reportDeposit(BlockPos pos) {
        lastRequest = ticks;
        LAST_REPORT_TICK.put(pos.asLong(), ticks);
        PacketDistributor.sendToServer(new OreDepositDiscoveryRequestPayload(pos));
    }
}
