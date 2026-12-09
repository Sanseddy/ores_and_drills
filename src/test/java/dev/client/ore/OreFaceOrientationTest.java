package dev.client.ore;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.client.ore.speck.ArgbImage;
import org.junit.jupiter.api.Test;

class OreFaceOrientationTest {
    private static final ArgbImage SPRITE = new ArgbImage(3, 2, new int[] {1, 2, 3, 4, 5, 6});

    @Test
    void preservesUprightTexturesRegardlessOfUvScale() {
        assertSame(SPRITE, OreFaceOrientation.fromEdges(0.75F, 0, 0, 0.5F).apply(SPRITE));
    }

    @Test
    void resolvesQuarterTurnFromTheActualFaceEdges() {
        ArgbImage rotated = OreFaceOrientation.fromEdges(0, 0.98F, -0.98F, 0).apply(SPRITE);

        assertEquals(2, rotated.width());
        assertEquals(3, rotated.height());
        assertArrayEquals(new int[] {3, 6, 2, 5, 1, 4}, rotated.pixels());
    }

    @Test
    void resolvesMirroringIndependentlyOfRotation() {
        ArgbImage mirrored = OreFaceOrientation.fromEdges(-0.98F, 0, 0, 0.98F).apply(SPRITE);
        assertArrayEquals(new int[] {3, 2, 1, 6, 5, 4}, mirrored.pixels());

        ArgbImage rotatedMirror = OreFaceOrientation.fromEdges(0, -0.98F, -0.98F, 0).apply(SPRITE);
        assertArrayEquals(new int[] {6, 3, 5, 2, 4, 1}, rotatedMirror.pixels());
    }

    @Test
    void overlayMirroringKeepsCoordinatesWithinTheSameSprite() {
        assertEquals(0.25F, OreQuadUv.overlayU(0.25F, false));
        assertEquals(0.75F, OreQuadUv.overlayU(0.25F, true));
        assertEquals(0.0F, OreQuadUv.overlayU(1.0F, true));
    }
}
