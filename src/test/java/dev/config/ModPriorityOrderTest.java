package dev.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ModPriorityOrderTest {
    @Test
    void userTemplateTakesPrecedenceAndFallbackOnlyAddsMissingMods() {
        assertEquals(
                List.of("create", "thermal", "mekanism"),
                ModPriorityOrder.snapshot(
                        List.of("create", "", " thermal "),
                        List.of("thermal", "mekanism", "create")));
    }

    @Test
    void aWorldGetsAnImmutableSnapshotIndependentFromFutureTemplateChanges() {
        var template = new ArrayList<>(List.of("thermal", "create"));
        var saved = ModPriorityOrder.snapshot(template, List.of());
        template.reversed().sort(String::compareTo);
        template.clear();
        template.add("mekanism");
        assertEquals(List.of("thermal", "create"), saved);
        assertThrows(UnsupportedOperationException.class, () -> saved.add("mekanism"));
        assertEquals(List.of(), ModPriorityOrder.snapshot(List.of(), List.of()));
    }
}
