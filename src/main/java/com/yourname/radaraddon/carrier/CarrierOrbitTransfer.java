package com.yourname.radaraddon.carrier;

import net.minecraft.util.Mth;

/**
 * 双圆公切线（进出场）：同向盘旋优先外切；算出场点 / 进场点 / 航线航迹角。
 * 角度约定与 {@link CarrierSteer#yawFromDir} 一致（机头 body 度）。
 */
public final class CarrierOrbitTransfer {

    private CarrierOrbitTransfer() {}

    public static final class Plan {
        public boolean valid;
        public String kind = "";
        public double exitX, exitZ;
        public double entryX, entryZ;
        /** 航渡航迹角（body deg） */
        public float legCourseDeg;
        /** 出场点处相对旧圆心的相位（atan2） */
        public float exitPhase;
        /** 进场点处相对新圆心的相位 */
        public float entryPhase;
        /** 评分：越小越好 */
        public double score = Double.POSITIVE_INFINITY;
    }

    /**
     * @param ax,az,ar 旧盘旋圆
     * @param bx,bz,br 新盘旋圆
     * @param fromX,fromZ 当前水平位置
     * @param fromCourseBody 当前航迹角（body deg）
     * @param ccw true=相位增加盘旋（与 {@code updateOrbitPose} 一致）
     */
    public static Plan compute(double ax, double az, double ar,
                               double bx, double bz, double br,
                               double fromX, double fromZ, float fromCourseBody,
                               boolean ccw) {
        Plan best = new Plan();
        considerDirect(best, ax, az, ar, bx, bz, br, fromX, fromZ, fromCourseBody, ccw);
        considerCross(best, ax, az, ar, bx, bz, br, fromX, fromZ, fromCourseBody, ccw);
        if (!best.valid) {
            // 退化：飞向新圆切点（最近点的切向进场）
            Plan fallback = radialEntry(bx, bz, br, fromX, fromZ, fromCourseBody, ccw);
            if (fallback.valid) return fallback;
        }
        return best;
    }

    /** 仅进场：当前位置不在旧圆上时（起飞结束 / 攻击回盘） */
    public static Plan entryOnly(double bx, double bz, double br,
                                 double fromX, double fromZ, float fromCourseBody,
                                 boolean ccw) {
        Plan best = new Plan();
        // 从点到圆的两条切线
        double dx = fromX - bx;
        double dz = fromZ - bz;
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist < br + 1e-3) {
            // 已在圆内/上：由 Session 走泪滴外拉，不再硬并入
            Plan p = new Plan();
            p.valid = true;
            p.kind = "INSIDE";
            p.exitX = fromX;
            p.exitZ = fromZ;
            p.entryX = fromX;
            p.entryZ = fromZ;
            p.entryPhase = (float) Math.atan2(dz, dx);
            p.legCourseDeg = fromCourseBody;
            p.exitPhase = p.entryPhase;
            p.score = 0;
            return p;
        }
        double ang = Math.atan2(dz, dx);
        double alpha = Math.acos(Mth.clamp(br / dist, -1.0, 1.0));
        for (int s = -1; s <= 1; s += 2) {
            double psi = ang + s * alpha;
            double ex = bx + br * Math.cos(psi);
            double ez = bz + br * Math.sin(psi);
            // 切点处 CCW 切向
            double tx = -Math.sin(psi);
            double tz = Math.cos(psi);
            if (!ccw) {
                tx = -tx;
                tz = -tz;
            }
            float tang = CarrierSteer.yawFromDir(tx, tz);
            // 从当前点到切点的航线应大致对准切点，且接近切向
            double ldx = ex - fromX;
            double ldz = ez - fromZ;
            float leg = CarrierSteer.yawFromDir(ldx, ldz);
            double align = Math.abs(CarrierSteer.shortestDeltaYaw(leg, tang));
            double turn = Math.abs(CarrierSteer.shortestDeltaYaw(fromCourseBody, leg));
            double score = turn + align * 0.5 + Math.sqrt(ldx * ldx + ldz * ldz) * 0.01;
            if (score < best.score) {
                best.valid = true;
                best.kind = "POINT_TANGENT";
                best.exitX = fromX;
                best.exitZ = fromZ;
                best.entryX = ex;
                best.entryZ = ez;
                best.legCourseDeg = leg;
                best.exitPhase = (float) Math.atan2(fromZ - bz, fromX - bx);
                best.entryPhase = (float) psi;
                best.score = score;
            }
        }
        return best;
    }

    private static Plan radialEntry(double bx, double bz, double br,
                                    double fromX, double fromZ, float fromCourseBody,
                                    boolean ccw) {
        return entryOnly(bx, bz, br, fromX, fromZ, fromCourseBody, ccw);
    }

    /** 外切（直接公切，同向） */
    private static void considerDirect(Plan best,
                                       double ax, double az, double ar,
                                       double bx, double bz, double br,
                                       double fromX, double fromZ, float fromCourseBody,
                                       boolean ccw) {
        double vx = bx - ax;
        double vz = bz - az;
        double d = Math.sqrt(vx * vx + vz * vz);
        if (d < 1e-3) return;
        double k = (ar - br) / d;
        if (Math.abs(k) > 0.999) return;
        double theta = Math.atan2(vz, vx);
        double phi = Math.acos(Mth.clamp(k, -1.0, 1.0));
        for (int s = -1; s <= 1; s += 2) {
            double psi = theta + s * phi;
            scoreCandidate(best, "EXTERNAL", ax, az, ar, bx, bz, br,
                    psi, psi, fromX, fromZ, fromCourseBody, ccw);
        }
    }

    /** 内切（交叉公切） */
    private static void considerCross(Plan best,
                                      double ax, double az, double ar,
                                      double bx, double bz, double br,
                                      double fromX, double fromZ, float fromCourseBody,
                                      boolean ccw) {
        double vx = bx - ax;
        double vz = bz - az;
        double d = Math.sqrt(vx * vx + vz * vz);
        if (d < ar + br + 1e-3) return;
        double k = (ar + br) / d;
        if (k > 0.999) return;
        double theta = Math.atan2(vz, vx);
        double phi = Math.acos(Mth.clamp(k, -1.0, 1.0));
        for (int s = -1; s <= 1; s += 2) {
            double psiA = theta + s * phi;
            double psiB = psiA + Math.PI;
            scoreCandidate(best, "INTERNAL", ax, az, ar, bx, bz, br,
                    psiA, psiB, fromX, fromZ, fromCourseBody, ccw);
        }
    }

    private static void scoreCandidate(Plan best, String kind,
                                       double ax, double az, double ar,
                                       double bx, double bz, double br,
                                       double psiA, double psiB,
                                       double fromX, double fromZ, float fromCourseBody,
                                       boolean ccw) {
        double ex = ax + ar * Math.cos(psiA);
        double ez = az + ar * Math.sin(psiA);
        double fx = bx + br * Math.cos(psiB);
        double fz = bz + br * Math.sin(psiB);
        double ldx = fx - ex;
        double ldz = fz - ez;
        double llen = Math.sqrt(ldx * ldx + ldz * ldz);
        if (llen < 0.5) return;
        float leg = CarrierSteer.yawFromDir(ldx, ldz);

        // 出场切向应与航渡同向（CCW：(-sin,cos)）
        double tx = -Math.sin(psiA);
        double tz = Math.cos(psiA);
        if (!ccw) {
            tx = -tx;
            tz = -tz;
        }
        float exitTang = CarrierSteer.yawFromDir(tx, tz);
        if (Math.abs(CarrierSteer.shortestDeltaYaw(exitTang, leg)) > 95f) {
            // 切向与航线反向 → 丢弃
            return;
        }

        float curPhase = (float) Math.atan2(fromZ - az, fromX - ax);
        double arc = arcCost(curPhase, (float) psiA, ccw);
        double turnToExit = Math.abs(CarrierSteer.shortestDeltaYaw(fromCourseBody, exitTang));
        double turnToLeg = Math.abs(CarrierSteer.shortestDeltaYaw(fromCourseBody, leg));
        double score = arc * ar * 0.35 + turnToExit * 0.4 + turnToLeg * 0.25 + llen * 0.02;
        // 外切略优先
        if ("EXTERNAL".equals(kind)) score *= 0.92;

        if (score < best.score) {
            best.valid = true;
            best.kind = kind;
            best.exitX = ex;
            best.exitZ = ez;
            best.entryX = fx;
            best.entryZ = fz;
            best.legCourseDeg = leg;
            best.exitPhase = (float) psiA;
            best.entryPhase = (float) psiB;
            best.score = score;
        }
    }

    /** 沿盘旋方向走到目标相位的弧长代价（弧度） */
    public static double arcCost(float fromPhase, float toPhase, boolean ccw) {
        double d = Mth.wrapDegrees(Math.toDegrees(toPhase - fromPhase));
        d = Math.toRadians(d);
        if (ccw) {
            if (d < 0) d += Math.PI * 2;
        } else {
            if (d > 0) d -= Math.PI * 2;
            d = -d;
        }
        return Math.abs(d);
    }

    /** 是否已转到出场相位附近（弧度差） */
    public static boolean nearPhase(float phase, float target, double slackRad) {
        double d = Math.abs(Mth.wrapDegrees(Math.toDegrees(phase - target)));
        return d <= Math.toDegrees(slackRad);
    }
}
