package dev.compat.xaero;

import dev.client.map.MapFeature;
import dev.client.map.OreMapMarkers;
import dev.client.map.OreMapPainter;
import dev.client.map.OreMapPatch;
import dev.client.map.OreMapTooltip;
import dev.client.map.OreMapTransform;
import dev.client.map.SeismicMapPoint;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import xaero.map.WorldMap;
import xaero.map.element.MapElementRenderHandler;
import xaero.map.element.render.ElementReader;
import xaero.map.element.render.ElementRenderInfo;
import xaero.map.element.render.ElementRenderLocation;
import xaero.map.element.render.ElementRenderProvider;
import xaero.map.element.render.ElementRenderer;
import xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider;

/**
 * Xaero's World Map layer, registered as a native map element so patches pan, zoom and clip with
 * the map and sit underneath waypoints. Only loaded when Xaero's World Map is installed.
 */
public final class XaeroWorldMapOreLayer
        extends ElementRenderer<MapFeature, XaeroWorldMapOreLayer.Context, XaeroWorldMapOreLayer> {
    private static final XaeroWorldMapOreLayer INSTANCE = new XaeroWorldMapOreLayer();
    private static final long HOVER_TIMEOUT_NANOS = 200_000_000L;
    private static MapElementRenderHandler registeredOn;
    private static OreMapPatch hoveredPatch;
    private static SeismicMapPoint hoveredPoint;
    private static long hoveredAt;

    private XaeroWorldMapOreLayer() {
        super(new Context(), new Provider(), new Reader());
    }

    /**
     * Xaero builds its element handler late in its own client load, so registration is retried each
     * tick.
     */
    public static void ensureRegistered() {
        if (!WorldMap.loaded) {
            return;
        }
        MapElementRenderHandler handler = WorldMap.mapElementRenderHandler;
        if (handler != null && handler != registeredOn) {
            handler.add(INSTANCE);
            registeredOn = handler;
        }
    }

    public static boolean isMapScreen(Screen screen) {
        // By name: GuiMap extends a class from the jar-in-jar xaerolib, which is not on the compile
        // classpath.
        return screen != null && screen.getClass().getName().equals("xaero.map.gui.GuiMap");
    }

    /** Factorio-style tooltip for the tile under the cursor, drawn after Xaero's own UI. */
    public static void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (System.nanoTime() - hoveredAt > HOVER_TIMEOUT_NANOS || !OreMapMarkers.isEnabled())
            return;
        if (hoveredPoint != null) {
            graphics.renderTooltip(
                    Minecraft.getInstance().font, hoveredPoint.label(), mouseX, mouseY);
        } else if (hoveredPatch != null) {
            OreMapTooltip.renderMapLabel(graphics, hoveredPatch, mouseX, mouseY);
        }
    }

    @Override
    public boolean shouldRender(ElementRenderLocation location, boolean pre) {
        return !pre && location == ElementRenderLocation.WORLD_MAP && OreMapMarkers.isEnabled();
    }

    @Override
    public boolean shouldBeDimScaled() {
        // Patches are stored in the coordinates of the dimension they belong to, which is the one
        // on screen.
        return false;
    }

    @Override
    public int getOrder() {
        return -1_000_000;
    }

    @Override
    public void preRender(
            ElementRenderInfo info,
            MultiBufferSource.BufferSource buffers,
            MultiTextureRenderTypeRendererProvider rendererProvider,
            boolean pre) {
        // Xaero batches its map frame; flushing it first keeps the patches above terrain and below
        // markers.
        buffers.endBatch();
        context.dimension = info.mapDimension;

        hoveredPatch = null;
        hoveredPoint = null;
        if (info.mapDimension != null) {
            double nearest =
                    (SeismicMapPoint.iconSize(info.scale) * 0.5D + 1.0D)
                            / Math.max(0.001D, info.scale);
            for (SeismicMapPoint point : OreMapMarkers.machines(info.mapDimension.location())) {
                double d = Math.hypot(point.mapX() - info.mouseX, point.mapZ() - info.mouseZ);
                if (d < nearest) {
                    hoveredPoint = point;
                    nearest = d;
                    hoveredAt = System.nanoTime();
                }
            }
            int mouseX = (int) Math.floor(info.mouseX);
            int mouseZ = (int) Math.floor(info.mouseZ);
            OreMapPatch patch = OreMapMarkers.patchAt(info.mapDimension.location(), mouseX, mouseZ);
            if (patch != null) {
                hoveredPatch = patch;
                hoveredAt = System.nanoTime();
            }
        }
    }

    @Override
    public void postRender(
            ElementRenderInfo info,
            MultiBufferSource.BufferSource buffers,
            MultiTextureRenderTypeRendererProvider rendererProvider,
            boolean pre) {}

    @Override
    public void renderElementShadow(
            MapFeature patch,
            boolean highlighted,
            float optionalScale,
            double partialX,
            double partialY,
            ElementRenderInfo info,
            GuiGraphics graphics,
            MultiBufferSource.BufferSource buffers,
            MultiTextureRenderTypeRendererProvider rendererProvider) {}

    @Override
    public boolean renderElement(
            MapFeature patch,
            boolean highlighted,
            double optionalDepth,
            float optionalScale,
            double partialX,
            double partialY,
            ElementRenderInfo info,
            GuiGraphics graphics,
            MultiBufferSource.BufferSource buffers,
            MultiTextureRenderTypeRendererProvider rendererProvider) {
        if (patch instanceof SeismicMapPoint point) {
            point.draw(
                    graphics,
                    (int) Math.round(partialX),
                    (int) Math.round(partialY),
                    255,
                    SeismicMapPoint.iconSize(info.scale));
            return true;
        }
        // The pose is centred on the deposit centre in real screen pixels; one block is info.scale
        // pixels.
        OreMapPainter.paint(
                graphics,
                (OreMapPatch) patch,
                OreMapTransform.axisAligned(info.scale, partialX, partialY),
                OreMapPainter.TILE_ALPHA,
                null,
                patch == hoveredPatch);
        return true;
    }

    static final class Context {
        private ResourceKey<Level> dimension;
        private List<MapFeature> patches = List.of();
        private int next;
    }

    private static final class Provider extends ElementRenderProvider<MapFeature, Context> {
        @Override
        public void begin(ElementRenderLocation location, Context context) {
            context.patches =
                    context.dimension == null
                            ? List.of()
                            : OreMapMarkers.features(context.dimension.location());
            context.next = 0;
        }

        @Override
        public boolean hasNext(ElementRenderLocation location, Context context) {
            return context.next < context.patches.size();
        }

        @Override
        public MapFeature getNext(ElementRenderLocation location, Context context) {
            return context.patches.get(context.next++);
        }

        @Override
        public void end(ElementRenderLocation location, Context context) {
            context.patches = List.of();
        }
    }

    private static final class Reader
            extends ElementReader<MapFeature, Context, XaeroWorldMapOreLayer> {
        @Override
        public boolean isHidden(MapFeature patch, Context context) {
            return patch.isEmpty();
        }

        @Override
        public double getRenderX(MapFeature patch, Context context, float partialTicks) {
            return patch.mapX();
        }

        @Override
        public double getRenderZ(MapFeature patch, Context context, float partialTicks) {
            return patch.mapZ();
        }

        /** Xaero's default test assumes icon-sized boxes; a patch scales with the zoom instead. */
        @Override
        public boolean isOnScreen(
                MapFeature patch,
                double cameraX,
                double cameraZ,
                int width,
                int height,
                double scale,
                double screenSizeBasedScale,
                double rendererDimDiv,
                Context context,
                float partialTicks) {
            double x = (patch.center().getX() - cameraX) * scale + width / 2.0D;
            double z = (patch.center().getZ() - cameraZ) * scale + height / 2.0D;
            double extent =
                    patch instanceof SeismicMapPoint
                            ? SeismicMapPoint.iconSize(scale) * 0.5D + 1.0D
                            : patch.extent() * scale + 1.0D;
            return x + extent >= 0.0D
                    && x - extent <= width
                    && z + extent >= 0.0D
                    && z - extent <= height;
        }

        @Override
        public int getInteractionBoxLeft(MapFeature patch, Context context, float partialTicks) {
            return 0;
        }

        @Override
        public int getInteractionBoxRight(MapFeature patch, Context context, float partialTicks) {
            return 0;
        }

        @Override
        public int getInteractionBoxTop(MapFeature patch, Context context, float partialTicks) {
            return 0;
        }

        @Override
        public int getInteractionBoxBottom(MapFeature patch, Context context, float partialTicks) {
            return 0;
        }

        @Override
        public int getRenderBoxLeft(MapFeature patch, Context context, float partialTicks) {
            return 0;
        }

        @Override
        public int getRenderBoxRight(MapFeature patch, Context context, float partialTicks) {
            return 0;
        }

        @Override
        public int getRenderBoxTop(MapFeature patch, Context context, float partialTicks) {
            return 0;
        }

        @Override
        public int getRenderBoxBottom(MapFeature patch, Context context, float partialTicks) {
            return 0;
        }

        @Override
        public int getLeftSideLength(MapFeature patch, Minecraft minecraft) {
            return 0;
        }

        @Override
        public String getMenuName(MapFeature patch) {
            return patch.mapName();
        }

        @Override
        public String getFilterName(MapFeature patch) {
            return getMenuName(patch);
        }

        @Override
        public int getMenuTextFillLeftPadding(MapFeature patch) {
            return 0;
        }

        @Override
        public int getRightClickTitleBackgroundColor(MapFeature patch) {
            return 0;
        }

        @Override
        public boolean shouldScaleBoxWithOptionalScale() {
            return false;
        }
    }
}
