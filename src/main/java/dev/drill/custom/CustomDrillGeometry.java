package dev.drill.custom;

/** Profile-relative geometry; inputs contain no Minecraft world state. */
final class CustomDrillGeometry {
    record Offset(int x, int y, int z) {}

    private CustomDrillGeometry() {}

    static boolean supportsBody(int width, int depth, int height) {
        return width >= 1 && width <= 7 && depth >= 1 && depth <= 7 && height >= 1 && height <= 4;
    }

    static Offset rotate(int frontX, int frontZ, int x, int y, int z) {
        return new Offset(-frontZ * x - frontX * z, y, frontX * x - frontZ * z);
    }

    static boolean onFace(int width, int depth, int height, int face, Offset cell) {
        int x = cell.x(), y = cell.y(), z = cell.z();
        if (x < 0 || x >= width || y < 0 || y >= height || z < 0 || z >= depth) return false;
        return switch (face) {
            case 0 -> z == 0;
            case 1 -> z == depth - 1;
            case 2 -> x == 0;
            case 3 -> x == width - 1;
            case 4 -> y == height - 1;
            case 5 -> y == 0;
            default -> false;
        };
    }

    static Offset port(int width, int depth, int height, int port) {
        int cx = (width - 1) / 2;
        int cz = (depth - 1) / 2;
        return switch (port) {
            case 0 -> new Offset(cx, 0, 0);         // front
            case 1 -> new Offset(cx, 0, depth - 1); // back
            case 2 -> new Offset(0, 0, cz);         // left
            case 3 -> new Offset(width - 1, 0, cz);// right
            case 4 -> new Offset(cx, height - 1, cz); // top
            case 5 -> new Offset(cx, 0, cz);        // bottom
            default -> throw new IllegalArgumentException("Invalid port " + port);
        };
    }
}
