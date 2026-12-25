package dev.client.map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.OresAndDrillsMod;
import dev.network.DiscoveredOreDepositPayload;
import dev.registry.ModBlocks;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Client-local, per-world discovery store shared by every supported map renderer. */
public final class OreMapMarkers {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /**
     * Live amounts change every tick while something mines; the file only needs to survive a
     * restart.
     */
    private static final int SAVE_DELAY_TICKS = 200;

    private static final Map<Long, OreMapPatch> PATCHES = new LinkedHashMap<>();
    private static final Map<SeismicMapPoint.Key, SeismicMapPoint> MACHINES = new LinkedHashMap<>();
    private static final OreMapLiveRefresh LIVE = new OreMapLiveRefresh();
    private static String loadedWorld = "";
    private static Path loadedFile;
    private static boolean enabled = true;
    private static int revision;
    private static int ticksUntilSave;
    private static Object loadedConnection;
    private static UUID serverWorldId;

    private OreMapMarkers() {}

    /** Selects storage only after the server has supplied the persistent ID of this exact world. */
    public static void setWorldId(UUID worldId) {
        Minecraft minecraft = Minecraft.getInstance();
        loadedConnection = minecraft.getConnection();
        serverWorldId = worldId;
        switchWorld("world:" + worldId);
    }

    public static void discover(DiscoveredOreDepositPayload payload) {
        ensureWorld();
        DiscoveredOreDeposit marker =
                new DiscoveredOreDeposit(
                        payload.depositId(),
                        payload.dimension(),
                        payload.center(),
                        payload.oreId(),
                        payload.tier(),
                        payload.color(),
                        payload.remainingOre(),
                        payload.initialOre(),
                        payload.cells().stream()
                                .map(
                                        cell ->
                                                new DiscoveredOreDeposit.OreMapCell(
                                                        cell.offsetX(),
                                                        cell.offsetZ(),
                                                        cell.remainingOre(),
                                                        cell.initialOre()))
                                .toList());
        OreMapPatch patch = new OreMapPatch(marker);
        OreMapPatch previous = PATCHES.put(marker.id(), patch);
        LIVE.discovered(patch);
        if (previous == null || !marker.equals(previous.deposit())) {
            revision++;
            scheduleSave();
        }
    }

    /** Resolves visible parts to one point per machine, without charting it yet. */
    static SeismicMapPoint unseenMachine(
            UUID player,
            ClientLevel level,
            BlockPos hit,
            net.minecraft.world.level.block.state.BlockState state) {
        BlockPos center = hit;
        SeismicMapPoint.Kind kind;
        if (state.is(ModBlocks.SEISMIC_STATION_PART.get())) {
            center = ModBlocks.SEISMIC_STATION_STRUCTURE.originFromPart(hit, state);
            kind = SeismicMapPoint.Kind.STATION;
        } else if (state.is(ModBlocks.EXPLORATION_DRILL_PART.get())) {
            center = ModBlocks.EXPLORATION_STRUCTURE.originFromPart(hit, state);
            kind = SeismicMapPoint.Kind.DIRECTIONAL;
        } else if (SeismicMapPoint.Kind.STATION.matches(state)) {
            kind = SeismicMapPoint.Kind.STATION;
        } else if (SeismicMapPoint.Kind.DIRECTIONAL.matches(state)) {
            kind = SeismicMapPoint.Kind.DIRECTIONAL;
        } else if (SeismicMapPoint.Kind.GEOPHONE.matches(state)) {
            kind = SeismicMapPoint.Kind.GEOPHONE;
        } else {
            return null;
        }
        if (!level.hasChunkAt(center) || !kind.matches(level.getBlockState(center))) return null;
        ensureWorld();
        if (loadedFile == null) return null;
        var key = new SeismicMapPoint.Key(player, level.dimension().location(), center.immutable());
        var point = new SeismicMapPoint(key, kind);
        return point.equals(MACHINES.get(key)) ? null : point;
    }

    /** Called only after the actual viewport and a clear sight line have been checked. */
    static void observeMachine(SeismicMapPoint point) {
        if (!point.equals(MACHINES.put(point.key(), point))) {
            revision++;
            scheduleSave();
        }
    }

    public static List<SeismicMapPoint> machines(ResourceLocation dimension) {
        ensureWorld();
        var player = Minecraft.getInstance().player;
        if (player == null) return List.of();
        UUID uuid = player.getUUID();
        return MACHINES.values().stream()
                .filter(p -> p.key().player().equals(uuid) && p.dimension().equals(dimension))
                .toList();
    }

    public static boolean visible(SeismicMapPoint point) {
        ensureWorld();
        var player = Minecraft.getInstance().player;
        return enabled
                && player != null
                && point.key().player().equals(player.getUUID())
                && point.equals(MACHINES.get(point.key()));
    }

    public static List<MapFeature> features(ResourceLocation dimension) {
        List<MapFeature> out = new ArrayList<>(inDimension(dimension));
        if (enabled) out.addAll(machines(dimension));
        return out;
    }

    private static void removeMissingMachines() {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.level.getGameTime() % 20L != 0L) return;
        UUID viewer = mc.player.getUUID();
        var dimension = mc.level.dimension().location();
        if (MACHINES.values()
                .removeIf(
                        p ->
                                p.key().player().equals(viewer)
                                        && p.dimension().equals(dimension)
                                        && p.center().closerThan(mc.player.blockPosition(), 64)
                                        && mc.level.hasChunkAt(p.center())
                                        && !p.kind().matches(mc.level.getBlockState(p.center())))) {
            revision++;
            scheduleSave();
        }
    }

    /**
     * A synced block amount changed; the map re-sums that column from client data on the next tick.
     */
    public static void markColumnDirty(ResourceLocation dimension, BlockPos pos) {
        LIVE.markColumn(dimension, pos.getX(), pos.getZ());
    }

    /**
     * Refreshes the patches from client-side chunk data once per tick and coalesces disk writes.
     */
    public static void tick() {
        ensureWorld();
        removeMissingMachines();
        if (LIVE.tick(PATCHES)) {
            revision++;
            scheduleSave();
        }
        if (ticksUntilSave > 0 && --ticksUntilSave == 0) {
            save();
        }
    }

    /** Client shutdown may disconnect without another tick to switch the active store. */
    public static void flush() {
        if (ticksUntilSave > 0) save();
    }

    /** Saves within {@link #SAVE_DELAY_TICKS}, however often the patches change in between. */
    private static void scheduleSave() {
        if (ticksUntilSave == 0) {
            ticksUntilSave = SAVE_DELAY_TICKS;
        }
    }

    /** Visible patches of one dimension; empty while the overlay is switched off. */
    public static List<OreMapPatch> inDimension(ResourceLocation dimension) {
        ensureWorld();
        if (!enabled) {
            return List.of();
        }
        ArrayList<OreMapPatch> result = new ArrayList<>();
        for (OreMapPatch patch : PATCHES.values()) {
            if (patch.dimension().equals(dimension) && !patch.isEmpty()) {
                result.add(patch);
            }
        }
        return result;
    }

    /**
     * Every stored patch regardless of the toggle, for integrations that manage their own overlay
     * objects.
     */
    public static Collection<OreMapPatch> all() {
        ensureWorld();
        return List.copyOf(PATCHES.values());
    }

    /** All known patches in this world, including hidden ones, for diagnostics. */
    public static int trackedCount() {
        ensureWorld();
        return PATCHES.size();
    }

    /** The newest version of a patch, or null while it is hidden, exhausted or unknown. */
    public static OreMapPatch visible(long id) {
        ensureWorld();
        OreMapPatch patch = PATCHES.get(id);
        return enabled && patch != null && !patch.isEmpty() ? patch : null;
    }

    /** The visible patch covering this block column, if any. */
    public static OreMapPatch patchAt(ResourceLocation dimension, int blockX, int blockZ) {
        for (OreMapPatch patch : inDimension(dimension)) {
            int dx = blockX - patch.center().getX();
            int dz = blockZ - patch.center().getZ();
            if (Math.abs(dx) <= patch.extent()
                    && Math.abs(dz) <= patch.extent()
                    && patch.cellAt(blockX, blockZ) != null) {
                return patch;
            }
        }
        return null;
    }

    /**
     * True when this column already belongs to a stored patch, hidden or not; those are kept live
     * client-side.
     */
    static boolean isCharted(ResourceLocation dimension, BlockPos pos) {
        ensureWorld();
        for (OreMapPatch patch : PATCHES.values()) {
            if (patch.dimension().equals(dimension)
                    && patch.cellAt(pos.getX(), pos.getZ()) != null) {
                return true;
            }
        }
        return false;
    }

    public static boolean isEnabled() {
        ensureWorld();
        return enabled;
    }

    /**
     * Increments whenever the stored patches or the toggle change; map layers rebuild when it
     * moves.
     */
    public static int revision() {
        ensureWorld();
        return revision;
    }

    public static void toggle() {
        setEnabled(!isEnabled());
    }

    public static void setEnabled(boolean value) {
        ensureWorld();
        if (enabled == value) {
            return;
        }
        enabled = value;
        revision++;
        save();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(
                    Component.translatable(
                            enabled
                                    ? "message.ores_and_drills.ore_map.enabled"
                                    : "message.ores_and_drills.ore_map.disabled"),
                    true);
        }
    }

    private static void ensureWorld() {
        Minecraft minecraft = Minecraft.getInstance();
        Object connection = minecraft.getConnection();
        if (connection != loadedConnection) {
            loadedConnection = connection;
            serverWorldId = null;
        }
        String world =
                connection == null
                        ? "menu"
                        : serverWorldId == null ? "pending" : "world:" + serverWorldId;
        switchWorld(world);
    }

    private static void switchWorld(String world) {
        if (world.equals(loadedWorld)) {
            return;
        }
        if (ticksUntilSave > 0) {
            // Still the old world's file: write the last live amounts before they are dropped.
            save();
        }
        loadedWorld = world;
        PATCHES.clear();
        MACHINES.clear();
        LIVE.reset();
        ticksUntilSave = 0;
        enabled = true;
        revision++;
        if ("menu".equals(world) || "pending".equals(world)) {
            loadedFile = null;
        } else {
            loadedFile =
                    Minecraft.getInstance()
                            .gameDirectory
                            .toPath()
                            .resolve("config")
                            .resolve(OresAndDrillsMod.MOD_ID)
                            .resolve("ore-map-" + digest(world) + ".json");
            load();
        }
    }

    private static String digest(String value) {
        try {
            byte[] bytes =
                    MessageDigest.getInstance("SHA-256")
                            .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(16);
            for (int index = 0; index < 8; index++) {
                result.append(String.format("%02x", bytes[index]));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void load() {
        if (loadedFile == null || !Files.isRegularFile(loadedFile)) {
            return;
        }
        try {
            JsonObject root =
                    JsonParser.parseString(Files.readString(loadedFile)).getAsJsonObject();
            enabled = !root.has("enabled") || root.get("enabled").getAsBoolean();
            JsonArray markers = root.getAsJsonArray("markers");
            JsonArray machines = root.getAsJsonArray("seismic");
            if (machines != null) {
                for (JsonElement element : machines) {
                    try {
                        JsonObject value = element.getAsJsonObject();
                        var dimension =
                                ResourceLocation.tryParse(value.get("dimension").getAsString());
                        if (dimension == null) continue;
                        var pos = BlockPos.of(value.get("pos").getAsLong());
                        var key =
                                new SeismicMapPoint.Key(
                                        UUID.fromString(value.get("player").getAsString()),
                                        dimension,
                                        pos);
                        var kind = SeismicMapPoint.Kind.valueOf(value.get("kind").getAsString());
                        MACHINES.put(key, new SeismicMapPoint(key, kind));
                    } catch (RuntimeException invalidEntry) {
                        OresAndDrillsMod.LOGGER.debug(
                                "Ignoring invalid seismic map point", invalidEntry);
                    }
                }
            }
            if (markers == null) return;
            for (JsonElement element : markers) {
                JsonObject value = element.getAsJsonObject();
                ResourceLocation dimension =
                        ResourceLocation.tryParse(value.get("dimension").getAsString());
                ResourceLocation ore = ResourceLocation.tryParse(value.get("ore").getAsString());
                if (dimension == null || ore == null) {
                    continue;
                }
                DiscoveredOreDeposit marker =
                        new DiscoveredOreDeposit(
                                value.get("id").getAsLong(),
                                dimension,
                                new BlockPos(
                                        value.get("x").getAsInt(),
                                        value.get("y").getAsInt(),
                                        value.get("z").getAsInt()),
                                ore,
                                value.get("tier").getAsInt(),
                                value.get("color").getAsInt(),
                                value.has("remaining") ? value.get("remaining").getAsLong() : 0L,
                                value.has("initial") ? value.get("initial").getAsLong() : 0L,
                                readCells(value));
                // Stale amounts are re-summed from client chunk data as soon as their chunks load.
                PATCHES.put(marker.id(), new OreMapPatch(marker));
            }
        } catch (RuntimeException | IOException exception) {
            OresAndDrillsMod.LOGGER.warn(
                    "Could not load discovered ore map markers from {}", loadedFile, exception);
        }
    }

    private static void save() {
        ticksUntilSave = 0;
        if (loadedFile == null || "menu".equals(loadedWorld) || "pending".equals(loadedWorld)) {
            return;
        }
        JsonObject root = new JsonObject();
        root.addProperty("format", 1);
        root.addProperty("enabled", enabled);
        JsonArray markers = new JsonArray();
        for (OreMapPatch patch : PATCHES.values()) {
            DiscoveredOreDeposit marker = patch.deposit();
            JsonObject value = new JsonObject();
            value.addProperty("id", marker.id());
            value.addProperty("dimension", marker.dimension().toString());
            value.addProperty("x", marker.center().getX());
            value.addProperty("y", marker.center().getY());
            value.addProperty("z", marker.center().getZ());
            value.addProperty("ore", marker.oreId().toString());
            value.addProperty("tier", marker.tier());
            value.addProperty("color", marker.color());
            value.addProperty("remaining", marker.remainingOre());
            value.addProperty("initial", marker.initialOre());
            JsonArray cells = new JsonArray();
            for (DiscoveredOreDeposit.OreMapCell cell : marker.cells()) {
                JsonObject cellValue = new JsonObject();
                cellValue.addProperty("x", cell.offsetX());
                cellValue.addProperty("z", cell.offsetZ());
                cellValue.addProperty("remaining", cell.remainingOre());
                cellValue.addProperty("initial", cell.initialOre());
                cells.add(cellValue);
            }
            value.add("cells", cells);
            markers.add(value);
        }
        root.add("markers", markers);
        JsonArray machines = new JsonArray();
        for (SeismicMapPoint point : MACHINES.values()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("dimension", point.dimension().toString());
            entry.addProperty("pos", point.center().asLong());
            entry.addProperty("player", point.key().player().toString());
            entry.addProperty("kind", point.kind().name());
            machines.add(entry);
        }
        root.add("seismic", machines);
        try {
            Files.createDirectories(loadedFile.getParent());
            Files.writeString(loadedFile, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            OresAndDrillsMod.LOGGER.warn(
                    "Could not save discovered ore map markers to {}", loadedFile, exception);
        }
    }

    private static List<DiscoveredOreDeposit.OreMapCell> readCells(JsonObject value) {
        JsonArray cells = value.getAsJsonArray("cells");
        if (cells == null) {
            return List.of(new DiscoveredOreDeposit.OreMapCell(0, 0, 0, 0));
        }
        ArrayList<DiscoveredOreDeposit.OreMapCell> result = new ArrayList<>(cells.size());
        for (JsonElement element : cells) {
            JsonObject cell = element.getAsJsonObject();
            result.add(
                    new DiscoveredOreDeposit.OreMapCell(
                            cell.get("x").getAsInt(), cell.get("z").getAsInt(),
                            cell.get("remaining").getAsInt(), cell.get("initial").getAsInt()));
        }
        return List.copyOf(result);
    }
}
