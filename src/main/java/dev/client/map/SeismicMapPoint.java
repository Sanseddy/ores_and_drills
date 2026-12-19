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
    public record Key(UUID player, ResourceLocation dimension, BlockPos center) {}

    @Override public ResourceLocation dimension() { return key.dimension(); }
    @Override public BlockPos center() { return key.center(); }
    @Override public double mapX() { return center().getX() + 0.5D; }
    @Override public double mapZ() { return center().getZ() + 0.5D; }

    public Component label() {
        return Component.translatable("block.ores_and_drills." + kind.blockId);
    }

    public void draw(GuiGraphics graphics, int x, int y, int alpha) {
        int dark = 0x242936 | (alpha << 24);
        int color = kind.rgb | (alpha << 24);
        graphics.fill(x - 2, y - 3, x + 3, y + 4, dark);
        graphics.fill(x - 3, y - 2, x + 4, y + 3, dark);
        graphics.fill(x - 1, y - 2, x + 2, y + 3, color);
        graphics.fill(x - 2, y - 1, x + 3, y + 2, color);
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

        public int rgb() { return rgb; }

        public boolean matches(BlockState state) {
            return switch (this) {
                case STATION -> state.is(ModBlocks.SEISMIC_STATION.get());
                case DIRECTIONAL -> state.is(ModBlocks.EXPLORATION_DRILL.get());
                case GEOPHONE -> state.is(ModBlocks.GEOPHONE.get());
            };
        }
    }
}
