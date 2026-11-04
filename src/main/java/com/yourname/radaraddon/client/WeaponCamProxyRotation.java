package com.yourname.radaraddon.client;

/**
 * WCAM-1：服务端包里的 yaw/pitch 是“视线约定”（Vec3.directionFromRotation：yaw=atan2(-x,z)，pitch=atan2(-y,h)），
 * 各弹实体自己的 yRot/xRot 约定不同（原版 Projectile 两个都取反）。替身按该实体的约定换算：
 * entYaw = yawSign·lookYaw + yawOff（yawOff 取 90° 整数倍），entPitch = pitchSign·lookPitch。
 * 见过活实体就按它实际的 yRot/xRot 学；没见过用默认。顶层不可变类（渲染/tick 数据类型约束）。
 */
public final class WeaponCamProxyRotation {
    public static final WeaponCamProxyRotation PROJECTILE = new WeaponCamProxyRotation(-1, 0f, -1, false);
    public static final WeaponCamProxyRotation LOOK = new WeaponCamProxyRotation(1, 0f, 1, false);

    /** 学习门槛：赢的一边残差上限、和另一边的最小差距（度）；俯仰太平时符号分不出，不学。 */
    static final double YAW_FIT = 12.0, YAW_MARGIN = 10.0;
    static final double PITCH_FIT = 15.0, PITCH_MARGIN = 8.0, PITCH_MIN = 8.0;

    public final int yawSign;
    public final float yawOff;
    public final int pitchSign;
    /** true：至少有一次按活实体学到了偏航。 */
    public final boolean learned;

    public WeaponCamProxyRotation(int yawSign, float yawOff, int pitchSign, boolean learned) {
        this.yawSign = yawSign >= 0 ? 1 : -1;
        this.yawOff = yawOff;
        this.pitchSign = pitchSign >= 0 ? 1 : -1;
        this.learned = learned;
    }

    public float yaw(float lookYaw) {
        return (float) WeaponCamProxyRules.wrapDegrees(yawSign * lookYaw + yawOff);
    }

    public float pitch(float lookPitch) {
        return pitchSign * lookPitch;
    }

    /** 用活实体一帧的实际 yRot/xRot 与它运动方向的视线角更新约定；分不清就保持原值。 */
    public WeaponCamProxyRotation learn(float entYaw, float entPitch, float lookYaw, float lookPitch) {
        int ys = yawSign;
        float yo = yawOff;
        boolean got = learned;
        double rPos = yawResidual(entYaw, lookYaw, 1), rNeg = yawResidual(entYaw, lookYaw, -1);
        double best = Math.min(rPos, rNeg), other = Math.max(rPos, rNeg);
        if (best < YAW_FIT && other - best > YAW_MARGIN) {
            ys = rPos <= rNeg ? 1 : -1;
            yo = quarter(entYaw - ys * lookYaw);
            got = true;
        }
        int ps = pitchSign;
        if (Math.abs(lookPitch) >= PITCH_MIN) {
            double pPos = Math.abs(WeaponCamProxyRules.wrapDegrees(entPitch - lookPitch));
            double pNeg = Math.abs(WeaponCamProxyRules.wrapDegrees(entPitch + lookPitch));
            double pb = Math.min(pPos, pNeg), po = Math.max(pPos, pNeg);
            if (pb < PITCH_FIT && po - pb > PITCH_MARGIN) ps = pPos <= pNeg ? 1 : -1;
        }
        if (ys == yawSign && yo == yawOff && ps == pitchSign && got == learned) return this;
        return new WeaponCamProxyRotation(ys, yo, ps, got);
    }

    static double yawResidual(float entYaw, float lookYaw, int sign) {
        double d = WeaponCamProxyRules.wrapDegrees(entYaw - sign * lookYaw);
        return Math.abs(WeaponCamProxyRules.wrapDegrees(d - quarter(d)));
    }

    static float quarter(double deg) {
        double q = Math.round(WeaponCamProxyRules.wrapDegrees(deg) / 90.0) * 90.0;
        return (float) (q == -180.0 ? 180.0 : q);
    }
}
