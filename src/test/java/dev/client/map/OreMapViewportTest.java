package dev.client.map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

class OreMapViewportTest {
    @Test
    void includesPeripheralBlocksOnlyWhenTheCurrentAspectAndFovShowThem() {
        Frustum wide = view(70, 16F / 9F, new Matrix4f(), 0, 0, 0);
        Frustum square = view(70, 1, new Matrix4f(), 0, 0, 0);
        Frustum zoomed = view(25, 16F / 9F, new Matrix4f(), 0, 0, 0);

        assertTrue(OreMapDiscoveryClient.sampleInView(wide, 11, 0, -10));
        assertTrue(OreMapDiscoveryClient.sampleInView(wide, -11, 6, -10));
        assertFalse(OreMapDiscoveryClient.sampleInView(square, 11, 0, -10));
        assertFalse(OreMapDiscoveryClient.sampleInView(zoomed, 11, 0, -10));
        assertFalse(OreMapDiscoveryClient.sampleInView(wide, 0, 8, -10));
        assertFalse(OreMapDiscoveryClient.sampleInView(wide, 0, 0, 10));
    }

    @Test
    void usesCameraPositionAndOrientationRatherThanWorldAxes() {
        var rotation = new Matrix4f().rotateY((float) (Math.PI / 2));
        Frustum view = view(70, 16F / 9F, rotation, 1000, 64, -400);

        assertTrue(OreMapDiscoveryClient.sampleInView(view, 1010, 64, -400));
        assertFalse(OreMapDiscoveryClient.sampleInView(view, 990, 64, -400));
    }

    private static Frustum view(
            float fov, float aspect, Matrix4f rotation, double x, double y, double z) {
        var projection =
                new Matrix4f().perspective((float) Math.toRadians(fov), aspect, 0.05F, 128);
        var out = new Frustum(rotation, projection);
        out.prepare(x, y, z);
        return out;
    }
}
