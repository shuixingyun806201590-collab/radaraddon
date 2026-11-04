package com.yourname.radaraddon.ecs2;

/**
 * ECS-UI: top-down footprint of the console's own hull for the weapon deployment plan. A coarse grid in the hull's own frame;
 * {@code h} holds, per cell (row-major, cols x rows), the height of the highest block above the hull bottom (0 = empty).
 * Placement: cell (i, j) centre sits at console-relative world (x, z) = o + ex * (i + .5) * cell + ez * (j + .5) * cell,
 * ex / ez being the hull's local +X / +Z unit directions projected on the world XZ plane; {@code oy} is the console-relative
 * world height of the hull bottom, so a cell's top is at oy + height (the plan's low-level masking arcs use it). A ground console has no hull
 * ({@link #NONE}). Pure data, top-level record.
 */
public record EcsHullPlan(int cols, int rows, float cell, float ox, float oy, float oz, float exX, float exZ, float ezX, float ezZ, byte[] h) {
    public static final int MAX = 48;
    public static final EcsHullPlan NONE = new EcsHullPlan(0, 0, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, new byte[0]);

    public boolean present() {
        return cols > 0 && rows > 0 && h.length == cols * rows;
    }

    /** Height byte of a cell, 0..255 (0 = no block in that column). */
    public int height(int i, int j) {
        if (i < 0 || j < 0 || i >= cols || j >= rows) return 0;
        return h[j * cols + i] & 0xFF;
    }

    public int maxHeight() {
        int m = 0;
        for (byte b : h) m = Math.max(m, b & 0xFF);
        return m;
    }

    /** Console-relative world X / Z of a hull-grid point given in cells (cell centre = i + .5). */
    public double worldX(double ci, double cj) {
        return ox + (exX * ci + ezX * cj) * cell;
    }

    public double worldZ(double ci, double cj) {
        return oz + (exZ * ci + ezZ * cj) * cell;
    }

    /**
     * Grid coordinates (in cells, fractional) of a console-relative world point, or null when the axes are degenerate.
     * Inverse of worldX / worldZ.
     */
    public double[] gridAt(double wx, double wz) {
        double det = exX * ezZ - ezX * exZ;
        if (Math.abs(det) < 1e-6 || !(cell > 0)) return null;
        double rx = (wx - ox) / cell, rz = (wz - oz) / cell;
        return new double[]{(rx * ezZ - ezX * rz) / det, (exX * rz - exZ * rx) / det};
    }

    /** Height byte of the cell under a console-relative world point (0 = outside / empty). */
    public int heightAt(double wx, double wz) {
        double[] c = gridAt(wx, wz);
        return c == null ? 0 : height((int) Math.floor(c[0]), (int) Math.floor(c[1]));
    }

    @Override public boolean equals(Object o) {
        return o instanceof EcsHullPlan p && p.cols == cols && p.rows == rows && p.cell == cell && p.ox == ox && p.oy == oy && p.oz == oz
                && p.exX == exX && p.exZ == exZ && p.ezX == ezX && p.ezZ == ezZ && java.util.Arrays.equals(p.h, h);
    }

    @Override public int hashCode() {
        return 31 * java.util.Objects.hash(cols, rows, cell, ox, oy, oz, exX, exZ, ezX, ezZ) + java.util.Arrays.hashCode(h);
    }
}
