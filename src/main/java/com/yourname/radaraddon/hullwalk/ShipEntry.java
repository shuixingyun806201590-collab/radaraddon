package com.yourname.radaraddon.hullwalk;

/**
 * PA-1: one way into a hull: the cabin cell just inside, the horizontal direction out, and the outside station (ship-local, at
 * the opening's level; the MC side finds the ground under it, at most one cell lower). Pure, top-level.
 */
public final class ShipEntry {
    public final int x, y, z, dx, dz;

    public ShipEntry(int x, int y, int z, int dx, int dz) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.dx = dx;
        this.dz = dz;
    }

    public int[] inside() {
        return new int[]{x, y, z};
    }

    /** The outside station at the opening's level (feet cell). */
    public int[] station() {
        return new int[]{x + dx, y, z + dz};
    }

    /** The k-th queue point along the outward normal ({@code step} cells per place, K7), ship-local feet position. */
    public double[] queuePoint(int k, double step) {
        return new double[]{x + dx + 0.5 + dx * step * k, y, z + dz + 0.5 + dz * step * k};
    }

    @Override
    public String toString() {
        return "entry(" + x + "," + y + "," + z + " out " + dx + "," + dz + ")";
    }
}
