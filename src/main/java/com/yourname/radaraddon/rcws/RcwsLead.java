package com.yourname.radaraddon.rcws;

import net.minecraft.world.phys.Vec3;

/**
 * 光电锁定提前量。战争雷霆地面光电是：锁定框留在目标现在的位置，
 * 沿速度方向画飞行线，飞行时间后的相遇点画空心圆，炮手把十字套到圆上。
 * 匀速直线、无下坠的近似；GP-1 起机炮弹是 CBC 实弹，HUD 和 AI 用 {@link GunPodBallistics#lead}。
 */
public final class RcwsLead {

    /** 和炮弹每 tick 位移一致，单位米/秒。 */
    public static final double CANNON_MPS = GunPodBallistics.SPEED * 20.0;

    private RcwsLead() {}

    /** 炮弹从 from 以恒定初速飞出时，目标匀速运动的相遇点。解不出就返回 null。 */
    public static Vec3 intercept(Vec3 from, Vec3 target, Vec3 velMps) {
        if (from == null || target == null) return null;
        Vec3 v = velMps == null ? Vec3.ZERO : velMps;
        Vec3 r = target.subtract(from);
        double s = CANNON_MPS;
        double a = v.lengthSqr() - s * s;
        double b = 2.0 * r.dot(v);
        double c = r.lengthSqr();
        double t = time(a, b, c);
        if (t < 0.0 || t > 4.0) return null;
        return target.add(v.scale(t));
    }

    private static double time(double a, double b, double c) {
        if (c < 1.0E-4) return 0.0;
        if (Math.abs(a) < 1.0E-3) {
            if (b >= -1.0E-4) return -1.0;
            return -c / b;
        }
        double disc = b * b - 4.0 * a * c;
        if (disc < 0.0) return -1.0;
        double root = Math.sqrt(disc);
        double t1 = (-b - root) / (2.0 * a);
        double t2 = (-b + root) / (2.0 * a);
        double t = -1.0;
        if (t1 > 0.02 && (t < 0.0 || t1 < t)) t = t1;
        if (t2 > 0.02 && (t < 0.0 || t2 < t)) t = t2;
        return t;
    }
}
