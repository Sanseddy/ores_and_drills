package dev.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class UvPaddedTextureSourceTest {
    @Test
    void extrusionKeepsDeclaredTexelsAndNeverCrossesTiles() {
        int width = 8, height = 8, step = 4;
        boolean[] used = new boolean[width * height];
        used[9] = used[10] = used[14] = used[49] = true;
        int[] nearest = UvPaddedTextureSource.nearestSamples(used, width, height, step);
        assertEquals(9, nearest[9]);
        assertEquals(10, nearest[10]);
        assertEquals(9, nearest[0]);
        assertEquals(14, nearest[7]);
        assertEquals(49, nearest[56]);
        assertEquals(-1, nearest[63]);
    }
}
