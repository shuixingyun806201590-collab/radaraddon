package com.yourname.radaraddon.console;

/**
 * 线缆几何（TK-007 §3.10，双端共用纯数学，坐标 = 相对核心的方块局部坐标）。A3 起两种折线：
 * <ul>
 *   <li><b>实际走线</b>（{@link #route}，平时画、剪线命中）：端子 → 垂直穿进本方块 → 从背面（竖板/斜台 = 背后，
 *       台面 / 核心 = 底下）穿出 → 在背面 / 台下走直角线槽 → 目标方块背面 → 穿出到目标端子。候选走法（6 种轴序 + 2 种
 *       台下走 × 两端各 2 种穿出）里取"穿过面板正面棱柱（面前 {@link #FRONT_DEPTH} 格）的长度 × 1000 + 埋在实心方块里的长度"
 *       最小的第一条：不挡正面是硬条件，其次尽量贴在方块外侧（背后看得见）。正面只剩端子上的插头。</li>
 *   <li><b>接线示意</b>（{@link #points}，旧的正面悬链：同面板贴面直线，否则抛物线垂度 0.15 L 封顶 0.6）：
 *       只在手持线缆 / 剪线钳时半透明画在正面，剪线也按它命中。</li>
 * </ul>
 * 重力取局部 −Y（船上 = 船的下方）。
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

    /** 端子插进方块的深度（过面后再进 3 px，保证在方块实体里转弯） */
    public static final double BACK_INSET = 3.0 / 16.0;
    /** 背面线槽离方块表面的距离；每条线再按车道错开 {@link #LANE} */
    public static final double BACK_GAP = 0.04;
    public static final double LANE = 0.035;
    public static final int LANES = 6;
    /** "正面棱柱"深度：面板正前方这么厚的空间里不许走线（端子插头除外） */
    public static final double FRONT_DEPTH = 0.75;
    /** 候选走法：三轴顺序（0 = x，1 = y，2 = z），前 6 条贴背面走，后 2 条下到台下（{@code UNDER}）走 */
    static final int[][] ORDERS = {{0, 1, 2}, {2, 1, 0}, {1, 0, 2}, {1, 2, 0}, {0, 2, 1}, {2, 0, 1}};
    public static final int CANDIDATES = ORDERS.length + 2;

    private ConsoleCablePath() {}

    /**
     * 线缆一端：端口点（已在面上抬 {@link ConsolePortGeometry#LIFT}）、面法线、所在方块最小角（相对核心）、穿出方向
     * （竖板 / 斜台 = 面朝向的反向，台面 / 核心 = 下）。
     */
    public record End(double[] port, double[] normal, double[] blockMin, int[] exit) {}

    /** 穿出方向：台面从底下出，竖板 / 斜台从背后出；核心端 = {@link #CORE_EXIT}。 */
    public static int[] exit(ConsoleFaceFrame f) {
        if (f.kind == ConsolePanelKind.DESK) return new int[]{0, -1, 0};
        net.minecraft.core.Direction back = f.facing.getOpposite();
        return new int[]{back.getStepX(), back.getStepY(), back.getStepZ()};
    }

    /** 面正前方那一格（相对本方块）：台面 = 上，其余 = 面朝向。那格被本台方块占着时，这块面的正面棱柱不算（看不见）。 */
    public static int[] frontNeighbour(ConsoleFaceFrame f) {
        if (f.kind == ConsolePanelKind.DESK) return new int[]{0, 1, 0};
        return new int[]{f.facing.getStepX(), f.facing.getStepY(), f.facing.getStepZ()};
    }

    /** 核心四面都是端口座：线从核心底下出 */
    public static final int[] CORE_EXIT = {0, -1, 0};

    /** 面板"正面棱柱"：面坐标系（原点 / right / up / normal / upLen，已加方块偏移）。 */
    public static double[] prism(ConsoleFaceFrame f, double ox, double oy, double oz) {
        return new double[]{f.ox + ox, f.oy + oy, f.oz + oz, f.rx, f.ry, f.rz, f.ux, f.uy, f.uz, f.nx, f.ny, f.nz, f.upLen};
    }

    /** 车道（0..LANES−1）：由两端字段确定性算出，双端一致（不依赖 record 的 hashCode 实现）。 */
    public static int lane(ConsoleCable c) {
        int h = endHash(c.out()) * 31 + endHash(c.in());
        h = h * 31 + c.type().ordinal();
        return Math.floorMod(h ^ (h >>> 7), LANES);
    }

    private static int endHash(ConsoleCableEnd e) {
        int h = ((e.dx() * 31 + e.dy()) * 31 + e.dz()) * 31 + e.code();
        h = h * 31 + (e.core() ? 1 : 0);
        return h * 31 + e.port().hashCode();
    }

    /** 端点 → [端口点, 方块内转弯点 S, 背面穿出点 X]。 */
    static double[][] stub(End e, int lane) {
        double[] p = e.port(), n = e.normal();
        double in = ConsolePortGeometry.LIFT + BACK_INSET;
        // 斜台下沿等处：插入深度不让转弯点出方块（离各面留 0.02）
        for (int k = 0; k < 3; k++) {
            if (Math.abs(n[k]) < 1e-9) continue;
            double lim = n[k] > 0 ? (p[k] - (e.blockMin()[k] + 0.02)) / n[k] : (p[k] - (e.blockMin()[k] + 0.98)) / n[k];
            in = Math.min(in, Math.max(ConsolePortGeometry.LIFT + 0.01, lim));
        }
        double[] s = {p[0] - n[0] * in, p[1] - n[1] * in, p[2] - n[2] * in};
        double[] x = s.clone();
        double off = BACK_GAP + lane * LANE;
        for (int k = 0; k < 3; k++) {
            int d = e.exit()[k];
            if (d > 0) x[k] = e.blockMin()[k] + 1 + off;
            else if (d < 0) x[k] = e.blockMin()[k] - off;
        }
        return new double[][]{p, s, x};
    }

    /**
     * 实际走线折线 {x0,y0,z0, …}（首点 = A 端口，末点 = B 端口）。
     *
     * @param fronts 全台正面棱柱（{@link #prism}），用于挑不挡视线的走法
     */
    public static double[] route(End a, End b, int lane, java.util.List<double[]> fronts) {
        return route(a, b, lane, fronts, java.util.List.of());
    }

    /**
     * @param solids 本台方块（成员 + 核心）的最小角（相对核心）：同样不挡正面的走法里，优先在方块外侧（背面 / 台下）走，
     *               线在背后看得见、能按颜色分辨，而不是钻进框架里
     */
    public static double[] route(End a, End b, int lane, java.util.List<double[]> fronts, java.util.List<int[]> solids) {
        double[] best = null;
        double bestScore = Double.MAX_VALUE;
        // 穿出方向：先用本端默认（背后 / 下），内角处背面正对别的面板时退到从底下穿出
        End[] as = variants(a), bs = variants(b);
        for (End ea : as) {
            for (End eb : bs) {
                double[][] sa = stub(ea, lane), sb = stub(eb, lane);
                double floor = Math.min(Math.min(sa[2][1], sb[2][1]),
                        Math.min(a.blockMin()[1], b.blockMin()[1]) - BACK_GAP - lane * LANE);
                for (int c = 0; c < CANDIDATES; c++) {
                    double[] pts = candidate(sa, sb, c, floor);
                    double score = blocked(pts, fronts) * 1000.0 + buried(pts, solids);
                    if (score < bestScore - 1e-9) {
                        bestScore = score;
                        best = pts;
                    }
                }
            }
        }
        return best;
    }

    /** 主干（去掉两端穿出段）在实心方块里的总长。 */
    public static double buried(double[] pts, java.util.List<int[]> solids) {
        double sum = 0;
        int segs = pts.length / 3 - 1;
        for (int i = 2; i < segs - 2; i++) {
            for (int[] b : solids) sum += inBox(pts, i, b);
        }
        return sum;
    }

    static double inBox(double[] pts, int i, int[] b) {
        double t0 = 0, t1 = 1, len = 0;
        for (int k = 0; k < 3; k++) {
            double p0 = pts[i * 3 + k], d = pts[i * 3 + 3 + k] - p0;
            len += d * d;
            double lo = b[k] + 1e-3, hi = b[k] + 1 - 1e-3;
            if (Math.abs(d) < 1e-12) {
                if (p0 < lo || p0 > hi) return 0;
                continue;
            }
            double ta = (lo - p0) / d, tb = (hi - p0) / d;
            if (ta > tb) {
                double x = ta;
                ta = tb;
                tb = x;
            }
            t0 = Math.max(t0, ta);
            t1 = Math.min(t1, tb);
            if (t1 <= t0) return 0;
        }
        return (t1 - t0) * Math.sqrt(len);
    }

    /** 默认穿出方向 + （不是向下时）向下穿出的备选。 */
    static End[] variants(End e) {
        if (e.exit()[1] < 0) return new End[]{e};
        return new End[]{e, new End(e.port(), e.normal(), e.blockMin(), CORE_EXIT.clone())};
    }

    /** 第 c 条候选（已去掉重复点）。 */
    static double[] candidate(double[][] sa, double[][] sb, int c, double floor) {
        java.util.List<double[]> pts = new java.util.ArrayList<>();
        pts.add(sa[0]);
        pts.add(sa[1]);
        pts.add(sa[2]);
        double[] cur = sa[2].clone(), tgt = sb[2];
        if (c < ORDERS.length) {
            for (int axis : ORDERS[c]) {
                cur = cur.clone();
                cur[axis] = tgt[axis];
                pts.add(cur);
            }
        } else {
            cur = cur.clone();
            cur[1] = floor;
            pts.add(cur);
            int first = c == ORDERS.length ? 0 : 2;
            cur = cur.clone();
            cur[first] = tgt[first];
            pts.add(cur);
            cur = cur.clone();
            cur[2 - first] = tgt[2 - first];
            pts.add(cur);
            cur = cur.clone();
            cur[1] = tgt[1];
            pts.add(cur);
        }
        pts.add(sb[2]);
        pts.add(sb[1]);
        pts.add(sb[0]);
        double[] out = new double[pts.size() * 3];
        int n = 0;
        for (double[] p : pts) {
            if (n > 0 && Math.abs(out[n - 3] - p[0]) < 1e-9 && Math.abs(out[n - 2] - p[1]) < 1e-9 && Math.abs(out[n - 1] - p[2]) < 1e-9) continue;
            out[n++] = p[0];
            out[n++] = p[1];
            out[n++] = p[2];
        }
        return java.util.Arrays.copyOf(out, n);
    }

    /**
     * 折线在正面棱柱里的总长（不算首尾两段：那是本端子插进面板的那一小段）。0 = 正面完全看不到线。
     */
    public static double blocked(double[] pts, java.util.List<double[]> fronts) {
        double sum = 0;
        int segs = pts.length / 3 - 1;
        for (int i = 1; i < segs - 1; i++) {
            for (double[] f : fronts) sum += inPrism(pts, i, f);
        }
        return sum;
    }

    /** 线段 i（点 i → i+1）落在棱柱 f 内的长度（三组平板裁剪）。 */
    public static double inPrism(double[] pts, int i, double[] f) {
        double ax = pts[i * 3] - f[0], ay = pts[i * 3 + 1] - f[1], az = pts[i * 3 + 2] - f[2];
        double dx = pts[i * 3 + 3] - pts[i * 3], dy = pts[i * 3 + 4] - pts[i * 3 + 1], dz = pts[i * 3 + 5] - pts[i * 3 + 2];
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-9) return 0;
        double t0 = 0, t1 = 1;
        double[][] slabs = {
                {ax * f[3] + ay * f[4] + az * f[5], dx * f[3] + dy * f[4] + dz * f[5], 0, 1},
                {(ax * f[6] + ay * f[7] + az * f[8]) / f[12], (dx * f[6] + dy * f[7] + dz * f[8]) / f[12], 0, 1},
                {ax * f[9] + ay * f[10] + az * f[11], dx * f[9] + dy * f[10] + dz * f[11], 1e-3, FRONT_DEPTH}};
        for (double[] sl : slabs) {
            double p0 = sl[0], dp = sl[1], lo = sl[2], hi = sl[3];
            if (Math.abs(dp) < 1e-12) {
                if (p0 < lo || p0 > hi) return 0;
                continue;
            }
            double ta = (lo - p0) / dp, tb = (hi - p0) / dp;
            if (ta > tb) {
                double tmp = ta;
                ta = tb;
                tb = tmp;
            }
            t0 = Math.max(t0, ta);
            t1 = Math.min(t1, tb);
            if (t1 <= t0) return 0;
        }
        return (t1 - t0) * len;
    }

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
