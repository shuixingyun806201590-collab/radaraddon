package com.yourname.radaraddon.dhground;

/** Allocation-free square spiral. A complete pass visits every cell once; it never asks Minecraft to load it. */
public final class DhGroundObjectScan {
    private int x, z, radius, ring, edge;
    private boolean center = true;
    public void reset(int x, int z, int radius) {
        this.x = x; this.z = z; this.radius = Math.max(0, Math.min(257, radius));
        ring = 1; edge = 0; center = true;
    }
    public long next() {
        if (center) { center = false; if (radius == 0) center = true; return DhGroundObjectChunk.key(x, z); }
        int side = edge / (2 * ring), i = edge % (2 * ring), dx, dz;
        switch (side) {
            case 0 -> { dx = -ring + i; dz = -ring; }
            case 1 -> { dx = ring; dz = -ring + i; }
            case 2 -> { dx = ring - i; dz = ring; }
            default -> { dx = -ring; dz = ring - i; }
        }
        if (++edge == 8 * ring) { edge = 0; if (++ring > radius) { ring = 1; center = true; } }
        return DhGroundObjectChunk.key(x + dx, z + dz);
    }
    /** Chunk footprint intersects the requested circle, with no int overflow at the world boundary. */
    public static boolean within(int cx, int cz, double x, double z, int radius) {
        double dx = Math.max(0, Math.abs(cx * 16.0 + 8 - x) - 8);
        double dz = Math.max(0, Math.abs(cz * 16.0 + 8 - z) - 8);
        return dx * dx + dz * dz <= (double) radius * radius;
    }
}
