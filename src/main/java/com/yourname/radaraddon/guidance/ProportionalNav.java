package com.yourname.radaraddon.guidance;

import net.minecraft.world.phys.Vec3;

/**
 * 真比例导引 / 增广比例导引（3D）。
 * <p>
 * 单位约定：位置为块；速度输入为块/秒；输出加速度为块/秒²。
 * 经典形式：{@code a = N · Vc · (ω × û)}，APN 再加 {@code (N/2)·a_t⊥}。
 */
public final class ProportionalNav {

    /** 纯 PN 导航比 */
    public static final double N_PN = 4.0;
    /** APN 导航比（略高，提前量更明显） */
    public static final double N_APN = 5.0;
    /** 把加速度换成期望速度方向时的增益（>1 → 更敢切提前量） */
    public static final double CMD_GAIN = 2.2;
    /** 中段与碰撞三角方向混合，让“提前点”肉眼更明显 */
    public static final double LEAD_BLEND = 0.38;
    public static final double LEAD_BLEND_MIN_DIST = 45.0;
    /** 对应 FlightKernelWork.KERNEL_GRAVITY_BPT (0.025 b/t = 10.0 m/s²) */
    public static final double GRAVITY_COMP_MPS2 = 10.0;

    private ProportionalNav() {}


    /**
     * @param missileVelBpt 实体 deltaMovement（块/tick）
     * @param targetVelMps  目标速度（块/秒）
     * @param prevTargetVelMps 上一拍目标速度；APN 用，可 null
     * @param useApn        true = APN
     * @param interceptHint 可选碰撞三角点；中段与 PN 方向混合
     */
    public static ProportionalNavCmd compute(
            Vec3 missilePos,
            Vec3 missileVelBpt,
            Vec3 targetPos,
            Vec3 targetVelMps,
            @org.jetbrains.annotations.Nullable Vec3 prevTargetVelMps,
            boolean useApn,
            @org.jetbrains.annotations.Nullable Vec3 interceptHint
    ) {
        return compute(missilePos, missileVelBpt, targetPos, targetVelMps, prevTargetVelMps, useApn, interceptHint, 0.05);
    }

    public static ProportionalNavCmd compute(
            Vec3 missilePos,
            Vec3 missileVelBpt,
            Vec3 targetPos,
            Vec3 targetVelMps,
            @org.jetbrains.annotations.Nullable Vec3 prevTargetVelMps,
            boolean useApn,
            @org.jetbrains.annotations.Nullable Vec3 interceptHint,
            double dtSec
    ) {
        Vec3 r = targetPos.subtract(missilePos);
        double dist = r.length();
        if (dist < 1.0e-4 || missileVelBpt == null) {
            return new ProportionalNavCmd(new Vec3(0, -1, 0), Vec3.ZERO, 0, 0, 0);
        }
        Vec3 los = r.scale(1.0 / dist);
        Vec3 vm = missileVelBpt.scale(20.0); // → 块/秒
        if (vm.lengthSqr() < 1.0e-6) {
            vm = los.scale(30.0);
        }
        Vec3 vt = targetVelMps == null ? Vec3.ZERO : targetVelMps;
        Vec3 vRel = vt.subtract(vm);

        double closing = -vRel.dot(los);
        Vec3 omega = r.cross(vRel).scale(1.0 / (dist * dist));
        double omegaMag = omega.length();

        // 过靶 / 张开：真实 PN 不再给假 Vc。继续导会 180° 回头。
        if (closing < 0.5) {
            Vec3 coast = vm.lengthSqr() > 1.0e-8 ? vm.normalize() : los;
            return new ProportionalNavCmd(coast, Vec3.ZERO, closing, omegaMag, 0);
        }

        double n = useApn ? N_APN : N_PN;
        Vec3 aCmd = omega.cross(los).scale(n * closing);
        double ax = aCmd.x - GRAVITY_COMP_MPS2 * los.y * los.x;
        double ay = aCmd.y + GRAVITY_COMP_MPS2 * (1.0 - los.y * los.y);
        double az = aCmd.z - GRAVITY_COMP_MPS2 * los.y * los.z;

        if (useApn && prevTargetVelMps != null) {
            double safeDt = Double.isFinite(dtSec) ? Math.max(0.05, Math.min(0.50, dtSec)) : 0.05;
            double invDt = 1.0 / safeDt;
            double atx = (vt.x - prevTargetVelMps.x) * invDt;
            double aty = (vt.y - prevTargetVelMps.y) * invDt;
            double atz = (vt.z - prevTargetVelMps.z) * invDt;
            double dot = atx * los.x + aty * los.y + atz * los.z;
            double k = n * 0.5;
            ax += (atx - los.x * dot) * k;
            ay += (aty - los.y * dot) * k;
            az += (atz - los.z * dot) * k;
        }
        aCmd = new Vec3(ax, ay, az);

        // 期望速度：当前速度 + 加速度·dt·增益
        Vec3 vDesire = vm.add(aCmd.scale(0.05 * CMD_GAIN));
        if (vDesire.lengthSqr() < 1.0e-8) {
            vDesire = los;
        }
        Vec3 desired = vDesire.normalize();

        // 中段混入碰撞三角方向 → “打提前量”更明显
        double leadAhead = 0.0;
        if (interceptHint != null && dist >= LEAD_BLEND_MIN_DIST) {
            Vec3 toLead = interceptHint.subtract(missilePos);
            if (toLead.lengthSqr() > 1.0e-4) {
                leadAhead = interceptHint.distanceTo(targetPos);
                Vec3 leadDir = toLead.normalize();
                double b = LEAD_BLEND;
                if (useApn) b = Math.min(0.55, b + 0.12);
                Vec3 blended = new Vec3(
                        desired.x * (1.0 - b) + leadDir.x * b,
                        desired.y * (1.0 - b) + leadDir.y * b,
                        desired.z * (1.0 - b) + leadDir.z * b
                );
                if (blended.lengthSqr() > 1.0e-8) {
                    desired = blended.normalize();
                }
            }
        }

        // 近距仅在极近段轻度抑制摆动，保留高速横飞提前量
        if (dist < 10.0) {
            desired = blendToward(desired, los, 0.20);
        }

        return new ProportionalNavCmd(desired, aCmd, closing, omegaMag, leadAhead);
    }

    private static Vec3 blendToward(Vec3 a, Vec3 b, double t) {
        Vec3 blended = new Vec3(
                a.x + (b.x - a.x) * t,
                a.y + (b.y - a.y) * t,
                a.z + (b.z - a.z) * t
        );
        return blended.lengthSqr() > 1.0e-8 ? blended.normalize() : a;
    }
}
