package dev.client.map;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/** An item on the discovery overlay, in the coordinates of its own dimension. */
public sealed interface MapFeature permits OreMapPatch, SeismicMapPoint {
    ResourceLocation dimension();

    BlockPos center();

    default int extent() {
        return 0;
    }

    default boolean isEmpty() {
        return false;
    }

    default double mapX() {
        return center().getX();
    }

    default double mapZ() {
        return center().getZ();
    }

    default String mapName() {
        return this instanceof SeismicMapPoint point
                ? point.label().getString()
                : OreMapTooltip.oreName((OreMapPatch) this).getString();
    }
}
