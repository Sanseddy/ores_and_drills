package dev.client.map;

import dev.registry.ModBlocks;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

/** A player-discovered machine, anchored to its controller, not to the hit part. */
public record SeismicMapPoint(Key key, Kind kind) implements MapFeature {
    public static final int ICON_SIZE = 11;
    public static final int ICON_RADIUS = ICON_SIZE / 2;

    public record Key(UUID player, ResourceLocation dimension, BlockPos center) {}

    @Override
    public ResourceLocation dimension() {
        return key.dimension();
    }

    @Override
    public BlockPos center() {
        return key.center();
    }

    @Override
    public double mapX() {
        return center().getX() + 0.5D;
    }

    @Override
    public double mapZ() {
        return center().getZ() + 0.5D;
    }

    public Component label() {
        return Component.translatable("block.ores_and_drills." + kind.blockId);
    }

    public static final int MIN_ICON_SIZE = 5;
    public static final int MAX_ICON_SIZE = 25;

    /** Zoom is measured in screen pixels per world block. Keep distant icons legible. */
    public static int iconSize(double zoom) {
        if (Double.isNaN(zoom)) return ICON_SIZE;
        return (int) Math.round(Math.clamp(ICON_SIZE * zoom, MIN_ICON_SIZE, MAX_ICON_SIZE));
    }

    /** Draw at the exact same centre and radius used by map hit testing. */
    public void draw(GuiGraphics graphics, int x, int y, int alpha, int size) {
        var pose = graphics.pose();
        pose.pushPose();
        try {
            float scale = (float) size / ICON_SIZE;
            pose.translate(x + 0.5F, y + 0.5F, 0.0F);
            pose.scale(scale, scale, 1.0F);
            pose.translate(-0.5F, -0.5F, 0.0F);
            drawGlyph(graphics, alpha);
        } finally {
            pose.popPose();
        }
    }

    private void drawGlyph(GuiGraphics graphics, int alpha) {
        int dark = 0x242936 | (alpha << 24);
        int color = kind.rgb | (alpha << 24);
        graphics.fill(-3, -5, 4, 6, dark);
        graphics.fill(-5, -3, 6, 4, dark);
        graphics.fill(-2, -4, 3, 5, color);
        graphics.fill(-4, -2, 5, 3, color);
    }

    public enum Kind {
        STATION("seismic_survey_station", 0x5CDEF4),
        DIRECTIONAL("exploration_drill", 0xFFBD55),
        GEOPHONE("geophone", 0xACEA75);

        private final String blockId;
        private final int rgb;

        Kind(String blockId, int rgb) {
            this.blockId = blockId;
            this.rgb = rgb;
        }

        public int rgb() {
            return rgb;
        }

        public boolean matches(BlockState state) {
            return switch (this) {
                case STATION -> state.is(ModBlocks.SEISMIC_STATION.get());
                case DIRECTIONAL -> state.is(ModBlocks.EXPLORATION_DRILL.get());
                case GEOPHONE -> state.is(ModBlocks.GEOPHONE.get());
            };
        }
    }
}
