package com.yourname.radaraddon.cannon.lance;

/**
 * 光束射线的纯数学（LANCE-1）：
 * <ul>
 * <li>{@link #loadedLength}：沿水平方向按区块 DDA 走，遇到第一个未加载区块就截短——只读已加载区块，
 *     不当空气穿过去（WorldShipRayClip 把未加载当空气，光束会看起来穿山）。</li>
 * <li>{@link #horizontalDistanceToSegment}：广播半径按“离光束线段”算，靶区附近的玩家也能看到。</li>
 * </ul>
 * 纯 Java。
 */
public final class LanceRayMath {
    private LanceRayMath() {}

    public interface ChunkTest {
        boolean loaded(int chunkX, int chunkZ);
    }

    /** @return 从起点到第一个未加载区块边界的长度（≤ len）；起点所在区块未加载返回 0。dx/dz 为单位方向的水平分量。 */
    public static double loadedLength(double fx, double fz, double dx, double dz, double len, ChunkTest test) {
        if (!(len > 0)) return 0.0;
        int cx = floorDiv16(fx);
        int cz = floorDiv16(fz);
        if (!test.loaded(cx, cz)) return 0.0;
        double h = Math.sqrt(dx * dx + dz * dz);
        if (h < 1.0e-9) return len; // 垂直射：只有一个区块
        int stepX = dx > 0 ? 1 : dx < 0 ? -1 : 0;
        int stepZ = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        double tMaxX = stepX == 0 ? Double.POSITIVE_INFINITY : (((stepX > 0 ? cx + 1 : cx) * 16.0) - fx) / dx;
        double tMaxZ = stepZ == 0 ? Double.POSITIVE_INFINITY : (((stepZ > 0 ? cz + 1 : cz) * 16.0) - fz) / dz;
        double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : 16.0 / Math.abs(dx);
        double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : 16.0 / Math.abs(dz);
        for (int guard = 0; guard < 4096; guard++) {
            double t;
            if (tMaxX < tMaxZ) {
                t = tMaxX;
                cx += stepX;
                tMaxX += tDeltaX;
            } else {
                t = tMaxZ;
                cz += stepZ;
                tMaxZ += tDeltaZ;
            }
            if (t >= len) return len;
            if (!test.loaded(cx, cz)) return Math.max(0.0, t);
        }
        return len;
    }

    static int floorDiv16(double v) {
        return (int) Math.floor(v / 16.0);
    }

    /** 点到线段的水平（XZ）距离。 */
    public static double horizontalDistanceToSegment(double px, double pz, double ax, double az, double bx, double bz) {
        double vx = bx - ax;
        double vz = bz - az;
        double l2 = vx * vx + vz * vz;
        double t = l2 < 1.0e-12 ? 0.0 : ((px - ax) * vx + (pz - az) * vz) / l2;
        t = Math.max(0.0, Math.min(1.0, t));
        double cx = ax + vx * t - px;
        double cz = az + vz * t - pz;
        return Math.sqrt(cx * cx + cz * cz);
    }

    public static boolean inBroadcast(double px, double pz, double ax, double az, double bx, double bz) {
        return horizontalDistanceToSegment(px, pz, ax, az, bx, bz) <= LanceTuning.BROADCAST_RADIUS;
    }

    /** 光柱截面上与 dir 垂直的“上”向量（尽量贴近世界 +Y），返回长度 1 的 {x,y,z}。 */
    public static double[] upOf(double dx, double dy, double dz) {
        double ux = 0, uy = 1, uz = 0;
        double dot = dx * ux + dy * uy + dz * uz;
        if (Math.abs(dot) > 0.98) { ux = 0; uy = 0; uz = 1; dot = dz; }
        double px = ux - dx * dot, py = uy - dy * dot, pz = uz - dz * dot;
        double l = Math.sqrt(px * px + py * py + pz * pz);
        return new double[]{px / l, py / l, pz / l};
    }
}
