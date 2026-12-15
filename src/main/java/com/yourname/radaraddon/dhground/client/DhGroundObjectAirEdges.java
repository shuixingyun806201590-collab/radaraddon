package com.yourname.radaraddon.dhground.client;

/** Immutable copies only. The DH center source and its backing pool can be released immediately.
 * A neighbour request uses the opposite edge of its source (NORTH needs the source's south edge). */
final class DhGroundObjectAirEdges {
    static final int MAX_DEPTH = 32, MAX_COUNT = 128; // <= 8 MiB of packed cells
    final int depth;
    final long created;
    private final long[] strips;

    DhGroundObjectAirEdges(long[] source, int layers) {
        depth = layers;
        created = System.nanoTime();
        strips = new long[4 * 64 * layers];
        for (int edge = 0; edge < 4; edge++)
            for (int i = 0; i < 64; i++)
                System.arraycopy(source, index(edge, i, 64) * layers, strips, (edge * 64 + i) * layers, layers);
    }

    static int direction(Object request) {
        if (request == null) return -1;
        return switch (((Enum<?>)request).name()) {
            case "NORTH" -> 0;
            case "SOUTH" -> 1;
            case "EAST" -> 2;
            case "WEST" -> 3;
            default -> -2;
        };
    }

    static int index(int edge, int i, int width) {
        return switch (edge) {
            case 0 -> i * width + width - 1;
            case 1 -> i * width;
            case 2 -> i;
            case 3 -> (width - 1) * width + i;
            default -> i;
        };
    }

    void restore(int edge, long[] out) {
        for (int i = 0; i < 64; i++)
            System.arraycopy(strips, (edge * 64 + i) * depth, out, index(edge, i, 64) * depth, depth);
    }
}
