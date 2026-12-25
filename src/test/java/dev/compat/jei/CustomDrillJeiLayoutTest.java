package dev.compat.jei;

import static org.junit.jupiter.api.Assertions.*;

import dev.drill.custom.CustomDrillViewerCatalog.Entry;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class CustomDrillJeiLayoutTest {
    private static Entry drill(String layout, String costs) {
        return new Entry(
                ResourceLocation.parse("test:steam_drill"),
                "Steam drill",
                3,
                ResourceLocation.withDefaultNamespace("diamond_pickaxe"),
                0,
                0,
                40,
                layout,
                costs);
    }

    @Test
    void defaultsStayInOriginalCategoryAndRetainAllSlots() {
        var layout = CustomDrillJeiLayout.read(drill("{}", "{}"));
        assertNull(layout.category());
        assertNotNull(layout.ore());
        assertNotNull(layout.result());
        assertNotNull(layout.fluid());
        assertNotNull(layout.drill());
        assertNotNull(layout.notes());
    }

    @Test
    void coordinatesAndDecorationsCustomizeStockCategoryWithoutOmittingAnchors() {
        var layout =
                CustomDrillJeiLayout.read(
                        drill(
                                """
                {
                    "layout":{"ore":[110,36],"result":[145,36]},
                    "background":"test:textures/gui/drill_jei.png",
                    "labels":[{"text":"Steam powered","x":26,"y":50,"width":40}],
                    "text_color":"#eeeeee"
                }
                """,
                                "{}"));
        assertNull(layout.category());
        assertEquals(new CustomDrillJeiLayout.Point(110, 36), layout.ore());
        assertEquals(new CustomDrillJeiLayout.Point(145, 36), layout.result());
        assertEquals("Steam powered", layout.labels().getFirst().text());
        assertEquals(0xEEEEEE, layout.textColor());
        assertTrue(layout.hasNotes(layout.notes().x(), layout.notes().y()));
        assertFalse(layout.hasNotes(layout.ore().x(), layout.ore().y()));
    }

    @Test
    void invalidLayoutFallsBackWithoutDroppingRequiredFields() {
        var layout =
                CustomDrillJeiLayout.read(
                        drill(
                                """
                {"layout":{"ore":[-1,8],"result":[100,8]},
                 "category":{"id":"test:steam_mining","title":"Steam mining"}}
                """,
                                "{}"));
        assertEquals(
                ResourceLocation.parse("ores_and_drills:custom_drills/test/steam_mining"),
                layout.category());
        assertEquals(new CustomDrillJeiLayout.Point(105, 8), layout.ore());
        assertEquals(new CustomDrillJeiLayout.Point(145, 8), layout.result());
        assertNotNull(layout.fluid());
        assertEquals("Steam mining", layout.categoryTitle());
    }

    @Test
    void costsAreSeparateFromPresentationAndOverflowDoesNotOmitRequirements() {
        var valid =
                CustomDrillJeiCosts.read(
                        drill(
                                "{}",
                                """
                {"fluid":[{"tank":"steam","filter":"#c:steam","amount":30,"unit":"CYCLE","minimum":50}],
                 "products":[{"tank":"outlet","id":"minecraft:water","amount":15}],
                 "dimensions":["minecraft:overworld"]}
                """));
        assertNotNull(valid);
        assertEquals(30, valid.uses().getFirst().amount());
        assertEquals(50, valid.uses().getFirst().minimum());
        assertEquals(15, valid.products().getFirst().amount());
        assertNull(CustomDrillJeiCosts.read(drill("{}", "{\"overflow\":true}")));
    }
}
