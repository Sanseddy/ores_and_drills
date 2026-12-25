package dev.client.drill;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.drill.custom.CustomDrillDebugMenu.InfoRow;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class CustomDrillInfoOptionsTest {
    @Test
    void hiddenRowsDoNotBuildComponentsAndEnabledRowsKeepTheirOrder() {
        int mask = (1 << InfoRow.STATE.ordinal()) | (1 << InfoRow.ITEM_PORT.ordinal());
        var lines = CustomDrillInfoOptions.lines(mask, row -> Component.literal(row.name()));
        assertEquals(
                List.of("STATE", "ITEM_PORT"), lines.stream().map(Component::getString).toList());
        assertEquals(
                List.of(),
                CustomDrillInfoOptions.lines(
                        0,
                        ignored -> {
                            throw new AssertionError("Hidden row was queried");
                        }));
    }
}
