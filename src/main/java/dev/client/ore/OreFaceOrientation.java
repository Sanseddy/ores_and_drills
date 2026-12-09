package dev.client.ore;

import dev.client.ore.speck.ArgbImage;

/** Relates the horizontal and vertical axes of a block face to the axes of its sprite. */
record OreFaceOrientation(boolean swapAxes, boolean flipU, boolean flipV) {
    static final OreFaceOrientation IDENTITY = new OreFaceOrientation(false, false, false);

    private static final float UV_EPSILON = 0.0001F;

    static OreFaceOrientation fromEdges(float rightU, float rightV, float downU, float downV) {
        if (Math.abs(rightV) < UV_EPSILON
                && Math.abs(downU) < UV_EPSILON
                && Math.abs(rightU) >= UV_EPSILON
                && Math.abs(downV) >= UV_EPSILON) {
            return new OreFaceOrientation(false, rightU < 0.0F, downV < 0.0F);
        }
        if (Math.abs(rightU) < UV_EPSILON
                && Math.abs(downV) < UV_EPSILON
                && Math.abs(rightV) >= UV_EPSILON
                && Math.abs(downU) >= UV_EPSILON) {
            return new OreFaceOrientation(true, downU < 0.0F, rightV < 0.0F);
        }
        return IDENTITY;
    }

    ArgbImage apply(ArgbImage sprite) {
        if (equals(IDENTITY)) {
            return sprite;
        }
        int width = swapAxes ? sprite.height() : sprite.width();
        int height = swapAxes ? sprite.width() : sprite.height();
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int u = swapAxes ? y : x;
                int v = swapAxes ? x : y;
                if (flipU) {
                    u = sprite.width() - 1 - u;
                }
                if (flipV) {
                    v = sprite.height() - 1 - v;
                }
                pixels[y * width + x] = sprite.get(u, v);
            }
        }
        return new ArgbImage(width, height, pixels);
    }
}
