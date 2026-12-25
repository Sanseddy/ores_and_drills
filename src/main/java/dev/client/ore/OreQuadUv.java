package dev.client.ore;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.model.IQuadTransformer;

/** The block-aligned texture axes used by Minecraft's default block-element UVs. */
final class OreQuadUv {
    private OreQuadUv() {}

    static void mapOverlayVertex(
            int[] vertices,
            int offset,
            Direction face,
            TextureAtlasSprite overlay,
            boolean mirror) {
        float u = Mth.clamp(faceU(vertices, offset, face), 0.0F, 1.0F);
        float v = Mth.clamp(faceV(vertices, offset, face), 0.0F, 1.0F);
        u = overlayU(u, mirror);
        float inset = overlay.uvShrinkRatio();
        vertices[offset + IQuadTransformer.UV0] =
                Float.floatToRawIntBits(overlay.getU(Mth.lerp(inset, u, 0.5F)));
        vertices[offset + IQuadTransformer.UV0 + 1] =
                Float.floatToRawIntBits(overlay.getV(Mth.lerp(inset, v, 0.5F)));
    }

    static float overlayU(float u, boolean mirror) {
        return mirror ? 1.0F - u : u;
    }

    static OreFaceOrientation orientation(BakedQuad quad) {
        int[] vertices = quad.getVertices();
        Direction face = quad.getDirection();
        int topLeft = 0;
        int topRight = 0;
        int bottomLeft = 0;
        float lowestSum = Float.POSITIVE_INFINITY;
        float highestDifference = Float.NEGATIVE_INFINITY;
        float lowestDifference = Float.POSITIVE_INFINITY;
        for (int vertex = 0; vertex < 4; vertex++) {
            int offset = vertex * IQuadTransformer.STRIDE;
            float u = faceU(vertices, offset, face);
            float v = faceV(vertices, offset, face);
            if (u + v < lowestSum) {
                lowestSum = u + v;
                topLeft = offset;
            }
            if (u - v > highestDifference) {
                highestDifference = u - v;
                topRight = offset;
            }
            if (u - v < lowestDifference) {
                lowestDifference = u - v;
                bottomLeft = offset;
            }
        }
        if (topLeft == topRight || topLeft == bottomLeft) {
            return OreFaceOrientation.IDENTITY;
        }

        TextureAtlasSprite sprite = quad.getSprite();
        float u0 = sprite.getUOffset(coord(vertices, topLeft + IQuadTransformer.UV0));
        float v0 = sprite.getVOffset(coord(vertices, topLeft + IQuadTransformer.UV0 + 1));
        float rightU = sprite.getUOffset(coord(vertices, topRight + IQuadTransformer.UV0)) - u0;
        float rightV = sprite.getVOffset(coord(vertices, topRight + IQuadTransformer.UV0 + 1)) - v0;
        float downU = sprite.getUOffset(coord(vertices, bottomLeft + IQuadTransformer.UV0)) - u0;
        float downV =
                sprite.getVOffset(coord(vertices, bottomLeft + IQuadTransformer.UV0 + 1)) - v0;
        return OreFaceOrientation.fromEdges(rightU, rightV, downU, downV);
    }

    static OreFaceProjection projection(BakedQuad quad) {
        int[] vertices = quad.getVertices();
        var face = quad.getDirection();
        var sprite = quad.getSprite();
        OreFaceProjection.Vertex[] corners = new OreFaceProjection.Vertex[4];
        int axis =
                switch (face.getAxis()) {
                    case X -> 0;
                    case Y -> 1;
                    case Z -> 2;
                };
        int sign = face.getAxisDirection().getStep();
        for (int i = 0; i < 4; i++) {
            int at = i * IQuadTransformer.STRIDE;
            corners[i] =
                    new OreFaceProjection.Vertex(
                            faceU(vertices, at, face),
                            faceV(vertices, at, face),
                            sprite.getUOffset(coord(vertices, at + IQuadTransformer.UV0)),
                            sprite.getVOffset(coord(vertices, at + IQuadTransformer.UV0 + 1)),
                            sign * coord(vertices, at + IQuadTransformer.POSITION + axis));
        }
        return new OreFaceProjection(corners[0], corners[1], corners[2], corners[3]);
    }

    private static float faceU(int[] vertices, int offset, Direction face) {
        int position = offset + IQuadTransformer.POSITION;
        return switch (face) {
            case DOWN, UP, SOUTH -> coord(vertices, position);
            case NORTH -> 1.0F - coord(vertices, position);
            case WEST -> coord(vertices, position + 2);
            case EAST -> 1.0F - coord(vertices, position + 2);
        };
    }

    private static float faceV(int[] vertices, int offset, Direction face) {
        int position = offset + IQuadTransformer.POSITION;
        return switch (face) {
            case DOWN -> 1.0F - coord(vertices, position + 2);
            case UP -> coord(vertices, position + 2);
            default -> 1.0F - coord(vertices, position + 1);
        };
    }

    private static float coord(int[] vertices, int offset) {
        return Float.intBitsToFloat(vertices[offset]);
    }
}
