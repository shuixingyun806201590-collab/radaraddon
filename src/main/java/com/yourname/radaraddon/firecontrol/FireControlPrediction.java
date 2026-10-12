package com.yourname.radaraddon.firecontrol;

import net.minecraft.world.phys.Vec3;

/** 最近一次弹道解，供炮弹落地日志对比。 */
public final class FireControlPrediction {

    private FireControlPrediction() {}

    public static volatile long targetId;
    public static volatile Vec3 targetPos = Vec3.ZERO;
    public static volatile Vec3 leadPos = Vec3.ZERO;
    public static volatile Vec3 aimPoint = Vec3.ZERO;
    public static volatile Vec3 gunPos = Vec3.ZERO;
    public static volatile double pitch, yaw, range, tof, charge, gravity, cd;
    public static volatile int maxTicks;
    public static volatile String loadLabel = "";
    public static volatile long updatedMs;

    /** 射击计算机开火窗口：Dual/Single 弹寿命拉到这么多 tick（约 12s / 1.5km 量级）。 */
    public static final int FC_DUAL_LIFE_TICKS = 240;
    private static volatile long fcFireUntilMs;

    public static void markFcFire() {
        fcFireUntilMs = System.currentTimeMillis() + 3000L;
    }

    public static boolean fcFireLive() {
        return System.currentTimeMillis() < fcFireUntilMs;
    }

    public static void publish(long id, Vec3 target, Vec3 lead, Vec3 aim, Vec3 gun,
                               FireControlSolution sol, MunitionLoadout load) {
        targetId = id;
        targetPos = target == null ? Vec3.ZERO : target;
        leadPos = lead == null ? Vec3.ZERO : lead;
        aimPoint = aim == null ? Vec3.ZERO : aim;
        gunPos = gun == null ? Vec3.ZERO : gun;
        if (sol != null) {
            pitch = sol.pitchDeg();
            yaw = sol.yawDeg();
            range = sol.horizontalRange();
            tof = sol.timeOfFlight();
        }
        if (load != null) {
            charge = load.charge();
            gravity = load.gravity();
            cd = load.cd();
            loadLabel = load.label();
            maxTicks = load.flightTicks();
        }
        updatedMs = System.currentTimeMillis();
    }

    public static boolean fresh(long maxAgeMs) {
        return updatedMs > 0 && System.currentTimeMillis() - updatedMs <= maxAgeMs;
    }
}
