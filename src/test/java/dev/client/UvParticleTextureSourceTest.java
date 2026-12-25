package dev.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class UvParticleTextureSourceTest {
    @Test
    void fullSizeRegionCopiesEveryTexel() {
        assertArrayEquals(
                IntStream.range(171, 187).toArray(),
                UvParticleTextureSource.samples(171, 16, 256, 256));
    }

    @Test
    void smallOpaqueRegionOnlySamplesInsideFace() {
        assertArrayEquals(
                new int[] {19, 19, 19, 19, 20, 20, 20, 20, 21, 21, 21, 21, 22, 22, 22, 22},
                UvParticleTextureSource.samples(19, 4, 128, 128));
    }

    @Test
    void highResolutionReplacementUsesSameNormalizedRegion() {
        assertArrayEquals(
                IntStream.iterate(39, n -> n + 2).limit(16).toArray(),
                UvParticleTextureSource.samples(19, 16, 128, 256));
        var last = UvParticleTextureSource.samples(126, 2, 128, 384);
        assertEquals(378, last[0]);
        assertEquals(383, last[15]);
    }
}
