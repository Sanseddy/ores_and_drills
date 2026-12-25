package dev.compat.journeymap;

import dev.OresAndDrillsMod;
import dev.client.map.OreMapMarkers;
import dev.client.map.OreMapPainter;
import dev.client.map.OreMapPatch;
import dev.client.map.OreMapTooltip;
import dev.client.map.SeismicMapPoint;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.client.display.Context;
import journeymap.api.v2.client.display.DisplayType;
import journeymap.api.v2.client.display.IOverlayListener;
import journeymap.api.v2.client.display.MarkerOverlay;
import journeymap.api.v2.client.display.PolygonOverlay;
import journeymap.api.v2.client.event.FullscreenRenderEvent;
import journeymap.api.v2.client.fullscreen.IThemeButton;
import journeymap.api.v2.client.model.MapImage;
import journeymap.api.v2.client.model.MapPolygonWithHoles;
import journeymap.api.v2.client.model.ShapeProperties;
import journeymap.api.v2.client.util.PolygonHelper;
import journeymap.api.v2.client.util.UIState;
import journeymap.api.v2.common.JourneyMapPlugin;
import journeymap.api.v2.common.event.FullscreenEventRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * JourneyMap integration through its public API: every patch becomes a native polygon overlay, so
 * it shows on the fullscreen map, the minimap and the web map, and the fullscreen toolbar gets a
 * native toggle button. The hover label is drawn by this plugin, as on the other maps; the overlays
 * carry no title, which JourneyMap would draw as a second label. Discovered by JourneyMap through
 * the annotation.
 */
@JourneyMapPlugin(apiVersion = "2.0.0")
public final class OreMapJourneyMapPlugin implements IClientPlugin {
    private static final ResourceLocation ICON =
            ResourceLocation.fromNamespaceAndPath(
                    OresAndDrillsMod.MOD_ID, "textures/gui/ore_map/ore_map_toggle_journeymap.png");
    private static final Map<Long, Shown> SHOWN = new HashMap<>();
    private static final Context.UI[] MACHINE_VIEWS = {Context.UI.Fullscreen, Context.UI.Minimap};
    private static final Map<SeismicMapPoint, EnumMap<Context.UI, MarkerOverlay>> MACHINES =
            new HashMap<>();
    private static final EnumMap<Context.UI, Integer> MACHINE_SIZES =
            new EnumMap<>(Context.UI.class);
    private static IClientAPI api;
    private static IThemeButton toggleButton;
    private static boolean tooltipTelemetrySupported = true;
    private static int syncedRevision;
    private static final int RETRY_TICKS = 100;

    /**
     * Amounts change every tick while something mines; rebuilding polygons twice a second is
     * plenty.
     */
    private static final int MIN_TICKS_BETWEEN_SYNCS = 10;

    private static Object syncedLevel;
    private static boolean syncedEnabled;
    private static int ticksSinceSync;
    private static int retryCooldown;
    private static boolean warned;
    private static Shown hoveredShown;

    @Override
    public String getModId() {
        return OresAndDrillsMod.MOD_ID;
    }

    /** JourneyMap's client API once it initialised this plugin, else null. */
    public static IClientAPI api() {
        return api;
    }

    @Override
    public void initialize(IClientAPI clientApi) {
        api = clientApi;
        FullscreenEventRegistry.ADDON_BUTTON_DISPLAY_EVENT.subscribe(
                OresAndDrillsMod.MOD_ID,
                event ->
                        toggleButton =
                                event.getThemeButtonDisplay()
                                        .addThemeToggleButton(
                                                I18n.get("gui.ores_and_drills.ore_map.toggle"),
                                                ICON,
                                                OreMapMarkers.isEnabled(),
                                                button -> {
                                                    OreMapMarkers.toggle();
                                                    button.setToggled(OreMapMarkers.isEnabled());
                                                }));
        FullscreenEventRegistry.FULLSCREEN_RENDER_EVENT.subscribe(
                OresAndDrillsMod.MOD_ID, OreMapJourneyMapPlugin::renderHoverLabel);
    }

    private static void renderHoverLabel(FullscreenRenderEvent event) {
        if (hoveredShown != null && hoveredShown.highlighted && OreMapMarkers.isEnabled()) {
            OreMapTooltip.renderMapLabel(
                    event.getGraphics(),
                    hoveredShown.patch(),
                    event.getMouseX(),
                    event.getMouseY());
        }
    }

    /** Mirrors the discovery store into JourneyMap overlays whenever it or the toggle changes. */
    public static void tick() {
        if (api == null || retryCooldown > 0 && --retryCooldown > 0) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            SHOWN.clear();
            MACHINES.clear();
            MACHINE_SIZES.clear();
            syncedLevel = null;
            return;
        }
        int revision = OreMapMarkers.revision();
        ticksSinceSync++;
        // A new level or a toggle is shown at once; changed amounts wait for the next sync slot.
        boolean urgent =
                minecraft.level != syncedLevel || OreMapMarkers.isEnabled() != syncedEnabled;
        try {
            if (!urgent
                    && (revision == syncedRevision || ticksSinceSync < MIN_TICKS_BETWEEN_SYNCS)) {
                if (!MACHINES.isEmpty()) syncMachineSizes();
                return;
            }
            if (minecraft.level != syncedLevel) {
                // A new world or dimension instance: start from a clean slate rather than trusting
                // old overlays.
                api.removeAll(OresAndDrillsMod.MOD_ID, DisplayType.Polygon);
                api.removeAll(OresAndDrillsMod.MOD_ID, DisplayType.Marker);
                MACHINES.clear();
                SHOWN.clear();
            }
            if (toggleButton != null) {
                toggleButton.setToggled(OreMapMarkers.isEnabled());
            }
            sync();
            syncMachines(minecraft.level.dimension().location());
            if (!MACHINES.isEmpty()) syncMachineSizes();
            if (toggleButton != null && tooltipTelemetrySupported) {
                try {
                    toggleButton.setTooltip(
                            I18n.get("gui.ores_and_drills.ore_map.toggle"),
                            I18n.get(
                                    "gui.ores_and_drills.ore_map.diagnostics",
                                    OreMapMarkers.trackedCount(),
                                    OreMapMarkers.revision()));
                } catch (LinkageError incompatibleTooltipApi) {
                    // Older optional API: keep the overlay and toggle working.
                    tooltipTelemetrySupported = false;
                }
            }
            syncedLevel = minecraft.level;
            syncedRevision = revision;
            syncedEnabled = OreMapMarkers.isEnabled();
            ticksSinceSync = 0;
        } catch (Exception exception) {
            // JourneyMap may still be setting up the world; try again shortly instead of giving up.
            if (!warned) {
                warned = true;
                OresAndDrillsMod.LOGGER.warn(
                        "Could not show ore deposits on JourneyMap yet; retrying", exception);
            }
            retryCooldown = RETRY_TICKS;
        }
    }

    private static void sync() throws Exception {
        if (!OreMapMarkers.isEnabled()) {
            // Polygons only: the plain removeAll(modId) also deletes the waypoints players placed
            // through this mod, and JourneyMap persists that deletion.
            api.removeAll(OresAndDrillsMod.MOD_ID, DisplayType.Polygon);
            SHOWN.clear();
            return;
        }
        Set<Long> present = new HashSet<>();
        for (OreMapPatch patch : OreMapMarkers.all()) {
            if (patch.isEmpty()) {
                continue;
            }
            present.add(patch.id());
            Shown shown = SHOWN.get(patch.id());
            if (shown != null && shown.patch() == patch) {
                continue;
            }
            if (shown != null) {
                if (hoveredShown == shown) {
                    hoveredShown = null;
                }
                shown.overlays().forEach(api::remove);
            }
            Shown replacement = overlaysFor(patch);
            for (PolygonOverlay overlay : replacement.overlays()) {
                api.show(overlay);
            }
            SHOWN.put(patch.id(), replacement);
        }
        SHOWN.entrySet()
                .removeIf(
                        entry -> {
                            if (present.contains(entry.getKey())) {
                                return false;
                            }
                            entry.getValue().overlays().forEach(api::remove);
                            if (hoveredShown == entry.getValue()) {
                                hoveredShown = null;
                            }
                            return true;
                        });
    }

    private static void syncMachines(ResourceLocation dimension) throws Exception {
        Set<SeismicMapPoint> wanted =
                OreMapMarkers.isEnabled()
                        ? new HashSet<>(OreMapMarkers.machines(dimension))
                        : Set.of();
        var iterator = MACHINES.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (!wanted.contains(entry.getKey())) {
                entry.getValue().values().forEach(api::remove);
                iterator.remove();
            }
        }
        for (SeismicMapPoint point : wanted) {
            var views = MACHINES.computeIfAbsent(point, p -> new EnumMap<>(Context.UI.class));
            for (Context.UI ui : MACHINE_VIEWS) {
                if (views.containsKey(ui)) continue;
                int size = MACHINE_SIZES.getOrDefault(ui, SeismicMapPoint.ICON_SIZE);
                var overlay =
                        new MarkerOverlay(
                                OresAndDrillsMod.MOD_ID, point.center(), machineIcon(point, size));
                overlay.setDimension(ResourceKey.create(Registries.DIMENSION, dimension))
                        .setOverlayGroupName(point.label().getString())
                        .setActiveUIs(ui)
                        .setMinZoom(0);
                api.show(overlay);
                views.put(ui, overlay);
            }
        }
    }

    private static void syncMachineSizes() throws Exception {
        for (Context.UI ui : MACHINE_VIEWS) {
            UIState state = api.getUIState(ui);
            if (state == null || !state.active || state.blockSize <= 0.0D) continue;
            int size = SeismicMapPoint.iconSize(state.blockSize);
            if (MACHINE_SIZES.getOrDefault(ui, SeismicMapPoint.ICON_SIZE) == size) continue;
            // Each view has its own zoom. Update only its overlays and only on a pixel-size change.
            for (var entry : MACHINES.entrySet()) {
                MarkerOverlay overlay = entry.getValue().get(ui);
                if (overlay == null) continue;
                overlay.setIcon(machineIcon(entry.getKey(), size));
                api.show(overlay);
            }
            MACHINE_SIZES.put(ui, size);
        }
    }

    private static MapImage machineIcon(SeismicMapPoint point, int size) {
        return new MapImage(
                        ResourceLocation.fromNamespaceAndPath(
                                OresAndDrillsMod.MOD_ID,
                                "textures/gui/ore_map/seismic_"
                                        + point.kind().name().toLowerCase(java.util.Locale.ROOT)
                                        + ".png"),
                        SeismicMapPoint.ICON_SIZE,
                        SeismicMapPoint.ICON_SIZE)
                .setDisplayWidth(size)
                .setDisplayHeight(size)
                .centerAnchors()
                .setBlur(false);
    }

    /**
     * One flat-coloured polygon (with holes) per connected part of the patch, like Factorio's map
     * tiles.
     */
    private static Shown overlaysFor(OreMapPatch patch) {
        ResourceKey<net.minecraft.world.level.Level> dimension =
                ResourceKey.create(Registries.DIMENSION, patch.dimension());
        List<PolygonOverlay> base = polygonsFor(patch, dimension, false);
        List<PolygonOverlay> checker = polygonsFor(patch, dimension, true);
        ArrayList<PolygonOverlay> all = new ArrayList<>(base.size() + checker.size());
        all.addAll(base);
        all.addAll(checker);
        Shown shown = new Shown(patch, List.copyOf(all), List.copyOf(checker));
        IOverlayListener listener =
                new IOverlayListener() {
                    @Override
                    public void onMouseMove(
                            UIState mapState,
                            Point2D.Double mousePosition,
                            BlockPos blockPosition) {
                        shown.setHighlighted(true);
                        hoveredShown = shown;
                    }

                    @Override
                    public void onMouseOut(
                            UIState mapState,
                            Point2D.Double mousePosition,
                            BlockPos blockPosition) {
                        shown.setHighlighted(false);
                        if (hoveredShown == shown) {
                            hoveredShown = null;
                        }
                    }
                };
        all.forEach(overlay -> overlay.setOverlayListener(listener));
        return shown;
    }

    private static List<PolygonOverlay> polygonsFor(
            OreMapPatch patch,
            ResourceKey<net.minecraft.world.level.Level> dimension,
            boolean outline) {
        int centerX = patch.center().getX();
        int centerZ = patch.center().getZ();
        int extent = patch.extent();
        Path2D.Double rows = new Path2D.Double(Path2D.WIND_NON_ZERO);
        for (int z = centerZ - extent; z < centerZ + extent; z++) {
            int runStart = Integer.MIN_VALUE;
            for (int x = centerX - extent; x <= centerX + extent; x++) {
                boolean filled =
                        x < centerX + extent
                                && patch.cellAt(x, z) != null
                                && (outline || ((x + z) & 1) == 0);
                if (filled && runStart == Integer.MIN_VALUE) {
                    runStart = x;
                } else if (!filled && runStart != Integer.MIN_VALUE) {
                    rows.append(new Rectangle2D.Double(runStart, z, x - runStart, 1.0D), false);
                    runStart = Integer.MIN_VALUE;
                }
            }
        }

        ShapeProperties shape =
                new ShapeProperties()
                        .setFillColor(patch.baseColor())
                        .setFillOpacity(outline ? 0.0F : OreMapPainter.TILE_ALPHA)
                        .setStrokeColor(0xFFFFFF)
                        .setStrokeOpacity(0.0F)
                        .setStrokeWidth(outline ? 2.0F : 0.0F);
        List<PolygonOverlay> overlays = new ArrayList<>();
        for (MapPolygonWithHoles polygon :
                PolygonHelper.createPolygonFromArea(new Area(rows), patch.center().getY())) {
            PolygonOverlay overlay =
                    new PolygonOverlay(OresAndDrillsMod.MOD_ID, dimension, shape, polygon);
            overlay.setOverlayGroupName(I18n.get("gui.ores_and_drills.ore_map.group"))
                    .setMinZoom(0)
                    .setDisplayOrder(outline ? -999 : -1000);
            overlays.add(overlay);
        }
        return overlays;
    }

    private static final class Shown {
        private final OreMapPatch patch;
        private final List<PolygonOverlay> overlays;
        private final List<PolygonOverlay> outlineOverlays;
        private boolean highlighted;

        private Shown(
                OreMapPatch patch,
                List<PolygonOverlay> overlays,
                List<PolygonOverlay> outlineOverlays) {
            this.patch = patch;
            this.overlays = overlays;
            this.outlineOverlays = outlineOverlays;
        }

        OreMapPatch patch() {
            return patch;
        }

        List<PolygonOverlay> overlays() {
            return overlays;
        }

        void setHighlighted(boolean value) {
            if (highlighted == value || api == null) {
                return;
            }
            highlighted = value;
            for (PolygonOverlay overlay : outlineOverlays) {
                overlay.getShapeProperties().setStrokeOpacity(value ? 1.0F : 0.0F);
                try {
                    api.show(overlay);
                } catch (Exception exception) {
                    OresAndDrillsMod.LOGGER.debug(
                            "Could not refresh JourneyMap ore hover", exception);
                }
            }
        }
    }
}
