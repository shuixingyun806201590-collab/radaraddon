package com.yourname.radaraddon.guidance.aam;

import net.minecraft.world.phys.Vec3;

/** 脱靶距 / 最近接近点（CPA）— 火控与机载雷达显示用。 */
public final class MissDistance {

    public record Cpa(double missMeters, double timeToCpaSec, boolean closing) {}

    private MissDistance() {}

    /**
     * 常速近似：相对运动直线 CPA。
     * @param mPos 导弹位置
     * @param mVel 导弹速度（块/tick）
     * @param tPos 目标位置
     * @param tVel 目标速度（块/tick）
     */
    public static Cpa compute(Vec3 mPos, Vec3 mVel, Vec3 tPos, Vec3 tVel) {
        if (mPos == null || tPos == null) return new Cpa(Double.POSITIVE_INFINITY, -1, false);
        Vec3 r = tPos.subtract(mPos);
        Vec3 v = (tVel != null ? tVel : Vec3.ZERO).subtract(mVel != null ? mVel : Vec3.ZERO);
        double vv = v.lengthSqr();
        if (vv < 1e-10) {
            return new Cpa(r.length(), -1, false);
        }
        double t = -r.dot(v) / vv; // ticks
        boolean closing = t > 0;
        if (t < 0) t = 0;
        Vec3 miss = r.add(v.scale(t));
        return new Cpa(miss.length(), t / 20.0, closing);
    }
}
