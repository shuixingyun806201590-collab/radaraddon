package com.yourname.radaraddon.firecontrol;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 炮弹追踪快照。必须是独立顶层类：挂在 {@code @EventBusSubscriber} 上的
 * 内部 record 会在 Forge {@code ModuleClassLoader} 下变成 {@code ClassNotFoundException}。
 */
public final class FireControlShellTraceSnap {
    public static final int TRAIL_CAP = 16;
    final Vec3 spawn;
    final Vec3 spawnVel;
    final long spawnTick;
    final ResourceKey<Level> dim;
    final String kind;
    int maxAge;
    int ticks;
    int missing;
    int hung;
    Vec3 lastPos;
    Vec3 lastVel = Vec3.ZERO;
    double maxSpeed;
    boolean impactLogged;
    boolean splashLogged;
    final float[] trailX = new float[TRAIL_CAP];
    final float[] trailY = new float[TRAIL_CAP];
    final float[] trailZ = new float[TRAIL_CAP];
    int trailN;
    int trailI;

    public FireControlShellTraceSnap(Vec3 spawn, Vec3 spawnVel, long spawnTick, int maxAge,
                              String kind, ResourceKey<Level> dim) {
        this.spawn = spawn;
        this.spawnVel = spawnVel;
        this.spawnTick = spawnTick;
        this.maxAge = maxAge;
        this.kind = kind == null ? "?" : kind;
        this.dim = dim;
        this.lastPos = spawn;
        this.lastVel = spawnVel == null ? Vec3.ZERO : spawnVel;
        this.maxSpeed = spawnVel == null ? 0 : spawnVel.length();
        pushTrail(spawn);
    }

    void pushTrail(Vec3 p) {
        if (p == null) return;
        trailX[trailI] = (float) p.x;
        trailY[trailI] = (float) p.y;
        trailZ[trailI] = (float) p.z;
        trailI = (trailI + 1) % TRAIL_CAP;
        if (trailN < TRAIL_CAP) trailN++;
    }

    int copyTrail(float[] ox, float[] oy, float[] oz, int max) {
        int n = Math.min(trailN, max);
        if (n <= 0) return 0;
        int start = (trailI - n + TRAIL_CAP) % TRAIL_CAP;
        for (int i = 0; i < n; i++) {
            int k = (start + i) % TRAIL_CAP;
            ox[i] = trailX[k];
            oy[i] = trailY[k];
            oz[i] = trailZ[k];
        }
        return n;
    }
}
