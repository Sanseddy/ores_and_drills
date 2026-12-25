package dev.drill.custom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.drill.custom.CustomDrillAppearance.RenderMode;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class CustomDrillRenderTypeTest {
    private static final String MODEL = "example:geo/steam.geo.json";
    private static final String TEXTURE = "minecraft:textures/block/diamond_block.png";

    @Test
    void defaultsToCutoutAndParsesEverySupportedMode() {
        assertEquals(RenderMode.CUTOUT, CustomDrillAppearance.empty().renderMode());

        JsonObject defaultJson = appearanceJson(null);
        assertEquals(
                RenderMode.CUTOUT,
                CustomDrillAppearance.parse(id(), 2, 2, 2, defaultJson).renderMode());

        for (RenderMode mode : RenderMode.values()) {
            CustomDrillAppearance parsed =
                    CustomDrillAppearance.parse(id(), 2, 2, 2, appearanceJson(mode.id()));
            assertTrue(parsed.modeled());
            assertEquals(mode, parsed.renderMode());
        }
    }

    @Test
    void rejectsUnknownNonStringAndModellessRenderType() {
        for (String invalid : List.of("glass", "SOLID", "cutout-mipped", "")) {
            JsonObject json = appearanceJson(invalid);
            assertThrows(
                    IllegalArgumentException.class,
                    () -> CustomDrillAppearance.parse(id(), 2, 2, 2, json),
                    "Accepted invalid render_type: " + invalid);
        }

        JsonObject number = new JsonObject();
        number.addProperty("model", MODEL);
        number.addProperty("texture", TEXTURE);
        number.addProperty("render_type", 1);
        assertThrows(
                IllegalArgumentException.class,
                () -> CustomDrillAppearance.parse(id(), 2, 2, 2, number));

        JsonObject withoutModel = new JsonObject();
        withoutModel.addProperty("render_type", "translucent");
        assertThrows(
                IllegalArgumentException.class,
                () -> CustomDrillAppearance.parse(id(), 2, 2, 2, withoutModel));

        JsonObject textureWithoutModel = new JsonObject();
        textureWithoutModel.addProperty("texture", TEXTURE);
        textureWithoutModel.addProperty("render_type", "cutout");
        assertThrows(
                IllegalArgumentException.class,
                () -> CustomDrillAppearance.parse(id(), 2, 2, 2, textureWithoutModel));
    }

    @Test
    void componentVisualParsesRenderTypeAndRejectsUnknownValues() {
        var definitions =
                CustomDrillComponents.parse(
                        JsonParser.parseString(
                                        """
                                        {"component_slots":{"head":1},
                                         "components":{
                                           "glass_tip":{"item":"minecraft:diamond","slot":"head",
                                             "visual":{"priority":10,"render_type":"translucent"}},
                                           "texture_tip":{"item":"minecraft:emerald","slot":"head",
                                             "visual":{"priority":20,"texture":"minecraft:textures/block/gold_block.png"}}}}
                                        """)
                                .getAsJsonObject(),
                        0,
                        CustomDrillAppearance.empty());
        var glass = definitions.byKey().get("glass_tip").visual();
        assertEquals(RenderMode.TRANSLUCENT, glass.renderMode());
        assertTrue(glass.hasPatch());
        assertEquals(null, definitions.byKey().get("texture_tip").visual().renderMode());

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        CustomDrillComponents.parse(
                                JsonParser.parseString(
                                                """
                                                {"component_slots":{"head":1},
                                                 "components":{"bad":{"item":"minecraft:diamond","slot":"head",
                                                   "visual":{"render_type":"glass"}}}}
                                                """)
                                        .getAsJsonObject(),
                                0,
                                CustomDrillAppearance.empty()));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        CustomDrillComponents.parse(
                                JsonParser.parseString(
                                                """
                                                {"component_slots":{"head":1},
                                                 "components":{"bad":{"item":"minecraft:diamond","slot":"head",
                                                   "visual":{"render_type":true}}}}
                                                """)
                                        .getAsJsonObject(),
                                0,
                                CustomDrillAppearance.empty()));
    }

    @Test
    void componentRenderTypeIsFieldLocalAndFollowsPriorityWithLexicalTieBreak() {
        CustomDrillAppearance base =
                CustomDrillAppearance.parse(id(), 2, 2, 2, appearanceJson("cutout_mipped"));

        var tie =
                CustomDrillComponents.resolveVisual(
                        base,
                        List.of(
                                new CustomDrillComponents.VisualEntry(
                                        "a", visual(10, RenderMode.SOLID, null)),
                                new CustomDrillComponents.VisualEntry(
                                        "z", visual(10, RenderMode.TRANSLUCENT, null))));
        assertEquals(RenderMode.SOLID, tie.appearance().renderMode());

        var higherPriority =
                CustomDrillComponents.resolveVisual(
                        base,
                        List.of(
                                new CustomDrillComponents.VisualEntry(
                                        "a", visual(10, RenderMode.SOLID, null)),
                                new CustomDrillComponents.VisualEntry(
                                        "z", visual(20, RenderMode.TRANSLUCENT, null))));
        assertEquals(RenderMode.TRANSLUCENT, higherPriority.appearance().renderMode());

        var higherTextureOnly =
                CustomDrillComponents.resolveVisual(
                        base,
                        List.of(
                                new CustomDrillComponents.VisualEntry(
                                        "a", visual(10, RenderMode.SOLID, null)),
                                new CustomDrillComponents.VisualEntry(
                                        "z",
                                        visual(
                                                20,
                                                null,
                                                ResourceLocation.parse(
                                                        "minecraft:textures/block/gold_block.png")))));
        assertEquals(RenderMode.SOLID, higherTextureOnly.appearance().renderMode());
        assertEquals(
                "minecraft:textures/block/gold_block.png",
                higherTextureOnly.appearance().texture().toString());

        var noPatch = CustomDrillComponents.resolveVisual(base, List.of());
        assertEquals(RenderMode.CUTOUT_MIPPED, noPatch.appearance().renderMode());

        assertNotEquals(
                noPatch.appearance().visualSignature(),
                higherPriority.appearance().visualSignature());
    }

    @Test
    void renderTypeRoundTripsInSyncTagAndLegacyTagKeepsBaseMode() {
        CustomDrillAppearance base =
                CustomDrillAppearance.parse(id(), 2, 2, 2, appearanceJson("cutout_mipped"));
        CustomDrillAppearance translucent =
                base.withVisual(
                        base.model(),
                        base.texture(),
                        base.workingTexture(),
                        RenderMode.TRANSLUCENT,
                        base.animations(),
                        base.workAnimationName(),
                        base.idleAnimationName(),
                        base.startupAnimationName(),
                        base.stopAnimationName(),
                        base.animationSpeed(),
                        base.boneOverrides());

        var tag = translucent.saveVisualSync();
        assertEquals("translucent", tag.getString("RenderType"));
        CustomDrillAppearance restored = CustomDrillAppearance.applyVisualSync(base, tag);
        assertEquals(RenderMode.TRANSLUCENT, restored.renderMode());
        assertEquals(translucent.visualSignature(), restored.visualSignature());

        tag.remove("RenderType");
        assertEquals(
                RenderMode.CUTOUT_MIPPED,
                CustomDrillAppearance.applyVisualSync(base, tag).renderMode());

        tag.putString("RenderType", "not_a_mode");
        assertEquals(
                RenderMode.CUTOUT_MIPPED,
                CustomDrillAppearance.applyVisualSync(base, tag).renderMode());

        assertEquals(
                "cutout", CustomDrillAppearance.empty().saveVisualSync().getString("RenderType"));
    }

    private static CustomDrillComponents.Visual visual(
            int priority, RenderMode mode, ResourceLocation texture) {
        return new CustomDrillComponents.Visual(
                priority, null, texture, null, mode, null, null, null, null, null, null, List.of());
    }

    private static JsonObject appearanceJson(String renderType) {
        JsonObject json = new JsonObject();
        json.addProperty("model", MODEL);
        json.addProperty("texture", TEXTURE);
        if (renderType != null) json.addProperty("render_type", renderType);
        return json;
    }

    private static ResourceLocation id() {
        return ResourceLocation.parse("example:render_type_test");
    }
}
