package com.yourname.radaraddon.carrier;

import net.minecraft.util.Mth;

/**
 * Dubins 最短路径（固定翼：只能前进 + 最小转弯半径）。
 * <p>
 * 公开资料：
 * <ul>
 *   <li><a href="https://en.wikipedia.org/wiki/Dubins_path">Wikipedia: Dubins path</a></li>
 *   <li>几何教程：
 *       <a href="https://gieseanw.wordpress.com/2012/10/21/a-comprehensive-step-by-step-tutorial-to-computing-dubins-paths/">
 *       Andy G — Computing Dubins Paths</a></li>
 *   <li>归一化公式参照
 *       <a href="https://github.com/AndrewWalker/Dubins-Curves">AndrewWalker/Dubins-Curves</a>
 *       （LSL/RSR/LSR/RSL/RLR/LRL）</li>
 * </ul>
 * 内部 Walker 约定：θ 从 +X 逆时针；映射到本模组 {@link CarrierSteer} 航向。
 */
public final class CarrierDubins {

    public enum Seg { L, S, R }

    public static final class Path {
        public boolean valid;
        public String word = "";
        public Seg s0 = Seg.S, s1 = Seg.S, s2 = Seg.S;
        /** 归一化段长（世界长度 = n * rho） */
        public double n0, n1, n2;
        public double total;
        public double rho;
        public double x0, z0;
        public float yaw0;
    }

    private CarrierDubins() {}

    public static Path shortest(double x0, double z0, float yaw0Deg,
                                double x1, double z1, float yaw1Deg,
                                double rho) {
        Path best = new Path();
        double r = Math.max(4.0, rho);
        best.rho = r;
        best.x0 = x0;
        best.z0 = z0;
        best.yaw0 = yaw0Deg;

        double th0 = toWalkerTheta(yaw0Deg);
        double th1 = toWalkerTheta(yaw1Deg);
        double dx = x1 - x0;
        double dy = z1 - z0;
        double D = Math.sqrt(dx * dx + dy * dy);
        double d = D / r;
        double theta = mod2pi(Math.atan2(dy, dx));
        double alpha = mod2pi(th0 - theta);
        double beta = mod2pi(th1 - theta);

        tryWord(best, "LSL", Seg.L, Seg.S, Seg.L, lsl(alpha, beta, d), r);
        tryWord(best, "RSR", Seg.R, Seg.S, Seg.R, rsr(alpha, beta, d), r);
        tryWord(best, "LSR", Seg.L, Seg.S, Seg.R, lsr(alpha, beta, d), r);
        tryWord(best, "RSL", Seg.R, Seg.S, Seg.L, rsl(alpha, beta, d), r);
        tryWord(best, "RLR", Seg.R, Seg.L, Seg.R, rlr(alpha, beta, d), r);
        tryWord(best, "LRL", Seg.L, Seg.R, Seg.L, lrl(alpha, beta, d), r);
        return best;
    }

    /** 沿路径世界弧长 s 采样位姿 */
    public static void sample(Path path, double sWorld, double[] outXZ, float[] outYaw) {
        if (path == null || !path.valid) {
            outXZ[0] = 0;
            outXZ[1] = 0;
            outYaw[0] = 0;
            return;
        }
        double[] xyth = {path.x0, path.z0, toWalkerTheta(path.yaw0)};
        double rem = Mth.clamp(sWorld, 0, path.total);
        rem = integrate(path.s0, path.n0 * path.rho, path.rho, rem, xyth);
        rem = integrate(path.s1, path.n1 * path.rho, path.rho, rem, xyth);
        integrate(path.s2, path.n2 * path.rho, path.rho, rem, xyth);
        outXZ[0] = xyth[0];
        outXZ[1] = xyth[1];
        outYaw[0] = fromWalkerTheta(xyth[2]);
    }

    public static void lookahead(Path path, double sWorld, double look, double[] outXZ, float[] outYaw) {
        if (path == null || !path.valid) {
            outXZ[0] = 0;
            outXZ[1] = 0;
            outYaw[0] = 0;
            return;
        }
        sample(path, Math.min(path.total, sWorld + Math.max(2.0, look)), outXZ, outYaw);
    }

    private static double integrate(Seg seg, double segLen, double rho, double rem, double[] xyth) {
        if (rem <= 1e-9 || segLen <= 1e-9) return rem;
        double use = Math.min(rem, segLen);
        double th = xyth[2];
        if (seg == Seg.S) {
            xyth[0] += Math.cos(th) * use;
            xyth[1] += Math.sin(th) * use;
        } else if (seg == Seg.L) {
            double phi = use / rho;
            xyth[0] += rho * (Math.sin(th + phi) - Math.sin(th));
            xyth[1] -= rho * (Math.cos(th + phi) - Math.cos(th));
            xyth[2] = mod2pi(th + phi);
        } else {
            double phi = use / rho;
            xyth[0] -= rho * (Math.sin(th - phi) - Math.sin(th));
            xyth[1] += rho * (Math.cos(th - phi) - Math.cos(th));
            xyth[2] = mod2pi(th - phi);
        }
        return rem - use;
    }

    private static void tryWord(Path best, String word, Seg a, Seg b, Seg c, double[] n, double rho) {
        if (n == null) return;
        double total = (n[0] + n[1] + n[2]) * rho;
        if (!Double.isFinite(total) || total < 0) return;
        if (!best.valid || total < best.total) {
            best.valid = true;
            best.word = word;
            best.s0 = a;
            best.s1 = b;
            best.s2 = c;
            best.n0 = n[0];
            best.n1 = n[1];
            best.n2 = n[2];
            best.total = total;
        }
    }

    // —— Andrew Walker 归一化公式 ——

    private static double[] lsl(double alpha, double beta, double d) {
        double tmp0 = d + Math.sin(alpha) - Math.sin(beta);
        double pSq = 2 + d * d - 2 * Math.cos(alpha - beta) + 2 * d * (Math.sin(alpha) - Math.sin(beta));
        if (pSq < 0) return null;
        double tmp1 = Math.atan2(Math.cos(beta) - Math.cos(alpha), tmp0);
        return new double[]{mod2pi(tmp1 - alpha), Math.sqrt(pSq), mod2pi(beta - tmp1)};
    }

    private static double[] rsr(double alpha, double beta, double d) {
        double tmp0 = d - Math.sin(alpha) + Math.sin(beta);
        double pSq = 2 + d * d - 2 * Math.cos(alpha - beta) + 2 * d * (Math.sin(beta) - Math.sin(alpha));
        if (pSq < 0) return null;
        double tmp1 = Math.atan2(Math.cos(alpha) - Math.cos(beta), tmp0);
        return new double[]{mod2pi(alpha - tmp1), Math.sqrt(pSq), mod2pi(tmp1 - beta)};
    }

    private static double[] lsr(double alpha, double beta, double d) {
        double pSq = -2 + d * d + 2 * Math.cos(alpha - beta) + 2 * d * (Math.sin(alpha) + Math.sin(beta));
        if (pSq < 0) return null;
        double p = Math.sqrt(pSq);
        double tmp2 = Math.atan2(-Math.cos(alpha) - Math.cos(beta), d + Math.sin(alpha) + Math.sin(beta))
                - Math.atan2(-2.0, p);
        return new double[]{mod2pi(tmp2 - alpha), p, mod2pi(tmp2 - beta)};
    }

    private static double[] rsl(double alpha, double beta, double d) {
        double pSq = -2 + d * d + 2 * Math.cos(alpha - beta) - 2 * d * (Math.sin(alpha) + Math.sin(beta));
        if (pSq < 0) return null;
        double p = Math.sqrt(pSq);
        double tmp2 = Math.atan2(Math.cos(alpha) + Math.cos(beta), d - Math.sin(alpha) - Math.sin(beta))
                - Math.atan2(2.0, p);
        return new double[]{mod2pi(alpha - tmp2), p, mod2pi(beta - tmp2)};
    }

    private static double[] rlr(double alpha, double beta, double d) {
        double tmp0 = (6. - d * d + 2 * Math.cos(alpha - beta) + 2 * d * (Math.sin(alpha) - Math.sin(beta))) / 8.;
        if (Math.abs(tmp0) > 1.) return null;
        double phi = Math.acos(tmp0);
        double at = Math.atan2(Math.cos(alpha) - Math.cos(beta), d - Math.sin(alpha) + Math.sin(beta));
        return new double[]{
                mod2pi(alpha - at + phi),
                mod2pi(-2 * phi + Math.PI * 2),
                mod2pi(beta - at + phi)
        };
    }

    private static double[] lrl(double alpha, double beta, double d) {
        double tmp0 = (6. - d * d + 2 * Math.cos(alpha - beta) + 2 * d * (-Math.sin(alpha) + Math.sin(beta))) / 8.;
        if (Math.abs(tmp0) > 1.) return null;
        double phi = Math.acos(tmp0);
        double at = Math.atan2(Math.cos(alpha) - Math.cos(beta), d + Math.sin(alpha) - Math.sin(beta));
        return new double[]{
                mod2pi(-alpha + at + phi),
                mod2pi(-2 * phi + Math.PI * 2),
                mod2pi(-beta + at + phi)
        };
    }

    /** body yaw° → Walker θ */
    private static double toWalkerTheta(float yawDeg) {
        double y = Math.toRadians(yawDeg);
        return Math.atan2(Math.cos(y), -Math.sin(y));
    }

    private static float fromWalkerTheta(double th) {
        return CarrierSteer.yawFromDir(Math.cos(th), Math.sin(th));
    }

    private static double mod2pi(double a) {
        double two = Math.PI * 2;
        a %= two;
        if (a < 0) a += two;
        return a;
    }
}
