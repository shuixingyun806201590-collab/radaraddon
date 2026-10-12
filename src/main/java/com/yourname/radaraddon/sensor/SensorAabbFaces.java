package com.yourname.radaraddon.sensor;

import java.util.ArrayList;
import java.util.List;

/** ≤32 outer faces from AABB (+ optional occupancy silhouette extrema). */
public final class SensorAabbFaces {
    public static final int MAX = 32;
    public static final int CELL = 8;

    private SensorAabbFaces() {}

    public static SensorFace[] box(double dx, double dy, double dz) {
        double hx = dx * 0.5, hy = dy * 0.5, hz = dz * 0.5;
        return new SensorFace[]{
                new SensorFace(hx, 0, 0, 1, 0, 0, dy * dz),
                new SensorFace(-hx, 0, 0, -1, 0, 0, dy * dz),
                new SensorFace(0, hy, 0, 0, 1, 0, dx * dz),
                new SensorFace(0, -hy, 0, 0, -1, 0, dx * dz),
                new SensorFace(0, 0, hz, 0, 0, 1, dx * dy),
                new SensorFace(0, 0, -hz, 0, 0, -1, dx * dy)
        };
    }

    /**
     * AABB plus up to 26 occupancy-derived faces. {@code top} is a packed bit grid
     * (row-major, {@code gw} wide) already sampled elsewhere — never scans unloaded worlds.
     */
    public static SensorFace[] fromOccupancy(double dx, double dy, double dz, byte[] top, int gw, int gh) {
        SensorFace[] base = box(dx, dy, dz);
        if (top == null || top.length == 0 || gw <= 0 || gh <= 0) return base;
        List<SensorFace> extra = new ArrayList<>(16);
        int minC = gw, maxC = -1, minR = gh, maxR = -1;
        for (int c = 0; c < gw; c++) {
            for (int r = 0; r < gh; r++) {
                if (!bit(top, c, r, gw)) continue;
                if (c < minC) minC = c;
                if (c > maxC) maxC = c;
                if (r < minR) minR = r;
                if (r > maxR) maxR = r;
            }
        }
        if (maxC < 0) return base;
        double hx = dx * 0.5, hz = dz * 0.5, hy = dy * 0.5;
        // bow/stern/beam extrema as extra scatterers
        extra.add(faceAt(dx, dy, dz, minC, (minR + maxR) * 0.5, gw, gh, hx, hy, hz));
        extra.add(faceAt(dx, dy, dz, maxC, (minR + maxR) * 0.5, gw, gh, hx, hy, hz));
        extra.add(faceAt(dx, dy, dz, (minC + maxC) * 0.5, minR, gw, gh, hx, hy, hz));
        extra.add(faceAt(dx, dy, dz, (minC + maxC) * 0.5, maxR, gw, gh, hx, hy, hz));
        int stepC = Math.max(1, (maxC - minC) / 6);
        int stepR = Math.max(1, (maxR - minR) / 5);
        for (int c = minC; c <= maxC && extra.size() < MAX - 6; c += stepC) {
            for (int r = minR; r <= maxR && extra.size() < MAX - 6; r += stepR) {
                if (!bit(top, c, r, gw)) continue;
                extra.add(faceAt(dx, dy, dz, c, r, gw, gh, hx, hy, hz));
            }
        }
        SensorFace[] out = new SensorFace[base.length + extra.size()];
        System.arraycopy(base, 0, out, 0, base.length);
        for (int i = 0; i < extra.size(); i++) out[base.length + i] = extra.get(i);
        return out;
    }

    private static SensorFace faceAt(double dx, double dy, double dz, double col, double row,
                                     int gw, int gh, double hx, double hy, double hz) {
        double u = gw <= 1 ? 0.5 : col / (double) (gw - 1);
        double v = gh <= 1 ? 0.5 : row / (double) (gh - 1);
        double ox = (u - 0.5) * dx;
        double oz = (v - 0.5) * dz;
        double nx = ox / Math.max(1e-3, hx);
        double nz = oz / Math.max(1e-3, hz);
        double area = Math.max(4.0, (dx * dz) / 32.0);
        return new SensorFace(ox, hy * 0.15, oz, nx, 0.2, nz, area);
    }

    private static boolean bit(byte[] bits, int col, int row, int width) {
        int idx = row * width + col;
        if (idx < 0 || (idx >> 3) >= bits.length) return false;
        return (bits[idx >> 3] & (1 << (idx & 7))) != 0;
    }

    public static String classify(double size) {
        if (size < 30) return "小型目标";
        if (size < 80) return "中型目标";
        return "大型目标";
    }
}
