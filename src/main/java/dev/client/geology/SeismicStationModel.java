package dev.client.geology;

import dev.OresAndDrillsMod;
import dev.world.geology.station.SeismicStationBlockEntity;
import dev.world.geology.station.StationState;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * Station model. The indicator lamps are part of the texture: green while working, amber when idle,
 * dark without power.
 */
public final class SeismicStationModel extends GeoModel<SeismicStationBlockEntity> {
    static final ResourceLocation GEOMETRY = id("geo/seismic_survey_station.geo.json");
    static final ResourceLocation ANIMATIONS =
            id("animations/seismic_survey_station.animation.json");
    private static final ResourceLocation ACTIVE_GEOMETRY =
            id("geo/seismic_survey_station_active.geo.json");
    private static final ResourceLocation OFF_GEOMETRY =
            id("geo/seismic_survey_station_off.geo.json");
    static final ResourceLocation TEXTURE = id("textures/block/seismic_survey_station.png");

    @Override
    public ResourceLocation getModelResource(SeismicStationBlockEntity animatable) {
        StationState state = animatable.state();
        // These models share the same bones; only the indicator-face UVs vary.
        if (state == StationState.NO_POWER) {
            return OFF_GEOMETRY;
        }
        return state == StationState.IDLE ? GEOMETRY : ACTIVE_GEOMETRY;
    }

    @Override
    public ResourceLocation getTextureResource(SeismicStationBlockEntity animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(SeismicStationBlockEntity animatable) {
        return ANIMATIONS;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(OresAndDrillsMod.MOD_ID, path);
    }
}
