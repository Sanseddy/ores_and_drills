package dev.client.drill;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TooltipBoundsTest {
    @Test
    void tooltipStaysInsideWindowWhenNeitherSideOfCursorHasEnoughSpace() {
        for (int screen : new int[] {64, 144, 320, 854}) {
            for (int cursor = 0; cursor < screen; cursor++) {
                int content = TooltipBounds.maxWidth(screen);
                int x = TooltipBounds.x(screen, cursor, content);
                assertTrue(x >= 8 && x + content <= screen - 8);
            }
        }
        assertEquals(22, TooltipBounds.x(320, 10, 100));
        assertEquals(198, TooltipBounds.x(320, 310, 100));
    }

    @Test
    void lineBudgetLeavesRoomForFrameAndTooltipFitsVertically() {
        assertEquals(0, TooltipBounds.maxLines(20));
        assertEquals(1, TooltipBounds.maxLines(29));
        assertEquals(22, TooltipBounds.maxLines(240));
        assertEquals(8, TooltipBounds.fit(120, -12, 72));
        assertEquals(40, TooltipBounds.fit(120, 110, 72));
    }
}
