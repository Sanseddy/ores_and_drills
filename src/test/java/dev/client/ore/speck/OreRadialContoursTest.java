package dev.client.ore.speck;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class OreRadialContoursTest {
    @Test
    void longDoubleStrokesAreThinnedWithoutTouchingASinglePixelContour() {
        int dark = 0xff301e16, shadow = 0xff4a2d24, mid = 0xff684339;
        int accent = 0xffa1806a, bright = 0xffc5aa91;
        int[] source = new int[256];
        int[] palette = {dark, shadow, mid, accent, bright};
        for (int i = 0; i < source.length; i++) source[i] = palette[i % palette.length];
        int[] field = new int[60 * 45];
        Arrays.fill(field, mid);
        for (int x = 7; x < 20; x++) field[7 * 60 + x] = field[8 * 60 + x] = bright;
        for (int x = 7; x < 20; x++) field[14 * 60 + x] = shadow;
        var trimmed =
                OreRadialContours.trimParallelRuns(
                        new ArgbImage(16, 16, source), new ArgbImage(60, 45, field));
        int max = 0;
        int run = 0;
        for (int x = 7; x < 20; x++) {
            if (trimmed.get(x, 7) == bright && trimmed.get(x, 8) == bright)
                max = Math.max(max, ++run);
            else run = 0;
            assertEquals(shadow, trimmed.get(x, 14));
        }
        assertTrue(max < 5);
    }
}
