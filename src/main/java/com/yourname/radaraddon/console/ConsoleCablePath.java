package com.yourname.radaraddon.console;

/**
 * 线缆几何（TK-007 §3.10，双端共用纯数学，坐标 = 相对核心的方块局部坐标）：
 * 同一面板内两端 → 贴面直线；跨面板 / 到核心 → 抛物线近似悬链（垂度 = 0.15 × 长度，封顶 0.6 格），
 * 段数随长度 3..16（"3 段折线"的细分版，远处 LOD 可只取首尾中点）。重力取局部 −Y（船上 = 船的下方）。
 */
public final class ConsoleCablePath {

    public static final double SAG_RATIO = 0.15;
    public static final double SAG_MAX = 0.6;
    public static final int MIN_SEGMENTS = 3;
    public static final int MAX_SEGMENTS = 16;
    /** 端点沿端口法线抬起，免得线从面板里钻出来 */
    public static final double LIFT = 0.03;
    /** 剪线钳命中半径（TK-007 §3.4） */
    public static final double CUT_RADIUS = 0.1;

    private ConsoleCablePath() {}

    public static double sag(double length) {
        return Math.min(SAG_MAX, SAG_RATIO * length);
    }

    public static int segments(double length) {
        return Math.max(MIN_SEGMENTS, Math.min(MAX_SEGMENTS, (int) Math.ceil(length * 4)));
    }

    /**
     * @param a,na 端点 A 位置与法线；{@code b,nb} 同
     * @param straight 两端在同一面板上（贴面直线）
     * @return 折线顶点 {x0,y0,z0, x1,y1,z1, …}
     */
    public static double[] points(double[] a, double[] na, double[] b, double[] nb, boolean straight) {
        double ax = a[0] + na[0] * LIFT, ay = a[1] + na[1] * LIFT, az = a[2] + na[2] * LIFT;
        double bx = b[0] + nb[0] * LIFT, by = b[1] + nb[1] * LIFT, bz = b[2] + nb[2] * LIFT;
        if (straight) return new double[]{ax, ay, az, bx, by, bz};
        double len = Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az));
        int n = segments(len);
        double sag = sag(len);
        double[] out = new double[(n + 1) * 3];
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            out[i * 3] = ax + (bx - ax) * t;
            out[i * 3 + 1] = ay + (by - ay) * t - 4 * sag * t * (1 - t);
            out[i * 3 + 2] = az + (bz - az) * t;
        }
        return out;
    }

    /**
     * 射线段 {@code o→o+d·tMax} 与折线胶囊（半径 {@link #CUT_RADIUS}）的最近命中参数 t（沿射线），无命中 → NaN。
     */
    public static double rayHit(double[] pts, double ox, double oy, double oz, double dx, double dy, double dz, double tMax) {
        double best = Double.NaN;
        for (int i = 0; i + 5 < pts.length; i += 3) {
            double t = raySegment(ox, oy, oz, dx, dy, dz, tMax,
                    pts[i], pts[i + 1], pts[i + 2], pts[i + 3], pts[i + 4], pts[i + 5], CUT_RADIUS);
            if (!Double.isNaN(t) && (Double.isNaN(best) || t < best)) best = t;
        }
        return best;
    }

    /** 两线段最近点；射线参数限制在 [0,tMax]，线段参数在 [0,1]；距离 ≤ r 时返回射线参数。 */
    static double raySegment(double ox, double oy, double oz, double dx, double dy, double dz, double tMax,
                             double px, double py, double pz, double qx, double qy, double qz, double r) {
        double ex = qx - px, ey = qy - py, ez = qz - pz;
        double wx = ox - px, wy = oy - py, wz = oz - pz;
        double a = dx * dx + dy * dy + dz * dz, b = dx * ex + dy * ey + dz * ez, c = ex * ex + ey * ey + ez * ez;
        double d = dx * wx + dy * wy + dz * wz, e = ex * wx + ey * wy + ez * wz;
        double den = a * c - b * b;
        double s, t;
        if (den < 1e-9 || c < 1e-9) {
            s = 0;
        } else {
            s = (b * e - c * d) / den;
        }
        s = Math.max(0, Math.min(tMax, s));
        t = c < 1e-9 ? 0 : (b * s + e) / c;
        t = Math.max(0, Math.min(1, t));
        if (a > 1e-9) s = Math.max(0, Math.min(tMax, (b * t - d) / a));
        double cx = ox + dx * s - (px + ex * t), cy = oy + dy * s - (py + ey * t), cz = oz + dz * s - (pz + ez * t);
        return cx * cx + cy * cy + cz * cz <= r * r ? s : Double.NaN;
    }
}
