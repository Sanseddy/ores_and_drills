package dev.drill.custom;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.util.List;
import org.junit.jupiter.api.Test;

final class CustomDrillGuiLayoutTest {
    private static CustomDrillGuiLayout parse(String input) {
        return CustomDrillGuiLayout.parse(
                JsonParser.parseString(input).getAsJsonObject(), List.of("steam"), 1, 9);
    }

    @Test
    void positionsInteractiveSlotsAndServerMetrics() {
        var gui =
                parse(
                        """
                {"width":194,"height":210,"inventory_x":12,"inventory_y":120,"status_text":{"fluid":"Add steam"},
                "slots":[{"kind":"output","x":150,"y":44},{"kind":"module","x":120,"y":64}],
                "widgets":[{"kind":"tank","binding":"steam","x":8,"y":30,"width":20,"height":50},
                {"kind":"label","binding":"status","text":"{status}","x":8,"y":8}]}
                """);
        assertEquals(194, gui.width());
        assertEquals(150, gui.slots().getFirst().x());
        assertEquals("tank:steam", gui.widgets().getFirst().binding());
        assertEquals("Add steam", gui.statusText().get("fluid"));
    }

    @Test
    void rejectsHiddenModulesAndOverlappingOrOutOfRangeSlots() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        parse(
                                """
                {"slots":[{"kind":"output","x":40,"y":40}]}
                """));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        parse(
                                """
                {"slots":[{"kind":"output","x":40,"y":40},
                {"kind":"module","x":40,"y":40}]}
                """));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        parse(
                                """
                {"slots":[{"kind":"output","index":12,"x":40,"y":40},
                {"kind":"module","x":60,"y":40}]}
                """));
    }
}
