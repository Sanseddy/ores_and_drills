package dev.drill.custom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonParser;
import dev.drill.custom.CustomDrillComponents.Definition;
import dev.drill.custom.CustomDrillComponents.Definitions;
import org.junit.jupiter.api.Test;

class CustomDrillComponentsTest {
    @Test
    void parsesSlotsEffectsVisualsAndRejectsInvalidDefinitions() {
        String json =
                """
{
  "component_slots": {"head": 1, "module": 2},
  "components": {
    "tip": {
      "item": "minecraft:diamond", "slot": "head",
      "effects": {"speed": 25, "energy": 10},
      "visual": {
        "priority": 10, "model": "test:geo/tip.geo.json",
        "texture": "minecraft:textures/block/diamond_block.png",
        "animations": "test:animations/tip.json",
        "work_animation": "animation.test.work",
        "startup_animation": "animation.test.start",
        "animation_speed": 1.5,
        "bones": [{"bone": "head", "scale": [1.2, 1.0, 1.0], "translate": [0, 1, 0]}]
      },
      "tooltip": "Diamond tip"
    },
    "module": {
      "item": "test:module", "slot": "module", "max_installed": 2,
      "requires": ["tip"], "incompatible": ["direct"],
      "effects": {"energy": -20, "productivity": 15},
      "conditions": {"dimensions": ["minecraft:overworld"], "min_y": -64, "max_y": 100}
    },
    "direct": {
      "item": "minecraft:emerald", "mode": "apply", "max_installed": 2,
      "effects": {"speed": 10, "energy": 15, "kinetic_load": 50, "fuel": -5}
    }
  }
}
""";
        Definitions definitions =
                CustomDrillComponents.parse(
                        JsonParser.parseString(json).getAsJsonObject(),
                        0,
                        CustomDrillAppearance.empty());
        assertEquals(1, definitions.slots().headSlots());
        assertEquals(2, definitions.slots().moduleSlots());
        assertEquals(3, definitions.byKey().size());
        Definition tip = definitions.byKey().get("tip");
        assertNotNull(tip);
        assertEquals(CustomDrillComponents.InstallMode.SLOT, tip.mode());
        assertEquals(CustomDrillComponents.SlotType.HEAD, tip.slotType());
        assertEquals(25, tip.effects().speed());
        assertEquals(1.5F, tip.visual().animationSpeed());
        assertEquals("head", tip.visual().bones().getFirst().bone());
        assertEquals(2, definitions.byKey().get("direct").maxInstalled());
        assertEquals(50, definitions.byKey().get("direct").effects().kineticLoad());

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        CustomDrillComponents.parse(
                                JsonParser.parseString(
                                                """
{"component_slots":{"head":0,"module":1},
 "components":{"a":{"item":"minecraft:diamond","slot":"head"}}}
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
{"component_slots":{"module":2},"components":{
  "a":{"item":"minecraft:diamond","slot":"module"},
  "b":{"item":"minecraft:diamond","slot":"module"}}}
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
{"component_slots":{"module":1},"components":{
  "a":{"item":"minecraft:diamond","slot":"module","requires":["missing"]}}}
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
{"component_slots":{"module":1},"components":{
  "a":{"item":"minecraft:diamond","mode":"apply","slot":"module"}}}
""")
                                        .getAsJsonObject(),
                                0,
                                CustomDrillAppearance.empty()));
    }
}
