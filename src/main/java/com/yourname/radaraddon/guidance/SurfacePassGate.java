package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.MissileDynamics;
import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.guidance.aam.AamKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 把 {@link SurfacePass} 接到实体存档。不改 {@code radaraddon_overshoot} 的旧语义。
 * 错过之后制导循环仍可调用 {@code hold}，但不再对同一目标发回头舵令。
 */
public final class SurfacePassGate {

    public static final String NBT_PHASE = "radaraddon_pass_phase";
    public static final String NBT_MIN = "radaraddon_pass_min";
    public static final String NBT_RECEDE = "radaraddon_pass_recede";
    public static final String NBT_STAMP = "radaraddon_pass_stamp";
    public static final String NBT_TARGET = "radaraddon_pass_target";

    private SurfacePassGate() {}

    public static boolean surface(Entity missile) {
        if (missile == null || AamKind.fromEntity(missile).isAam()) return false;
        String n = missile.getClass().getName().toLowerCase();
        return n.contains("agm") || n.contains("cruise") || n.contains("armmissile")
                || n.contains("tvguided") || n.contains("tv_guided")
                || n.contains("groundmissile") || n.contains("groundnuclear")
                || n.contains("antitank");
    }

    public static boolean missed(Entity missile) {
        return missile != null && missile.getPersistentData().getInt(NBT_PHASE) == SurfacePassSnap.MISSED;
    }

    /**
     * @param targetVel 目标速度，单位是格/秒，和制导层 {@code targetVelMps} 一致
     * @return true 时调用方只许惯性推进，不许再追这个目标
     */
    public static boolean suppress(Entity missile, Vec3 trueTarget, Vec3 targetVel, boolean shaping, long targetId) {
        if (!surface(missile)) return false;
        long now = missile.level() != null ? missile.level().getGameTime() : missile.tickCount;
        SurfacePassSnap snap = load(missile);
        boolean wasMissed = snap.phase == SurfacePassSnap.MISSED;
        if (wasMissed && (targetId == 0L || targetId == snap.targetId)) return true;
        Vec3 pos = com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile);
        Vec3 vel = com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(missile);
        if (pos == null) pos = missile.position();
        if (vel == null) vel = Vec3.ZERO;
        Vec3 aim = trueTarget == null ? pos : trueTarget;
        Vec3 los = aim.subtract(pos);
        double dist = los.length();
        double rear = 0.0;
        // 制导层传入格/秒。相对速度必须先换成格/tick，不能和弹体速度直接相减。
        Vec3 tgtMps = targetVel == null ? Vec3.ZERO : targetVel;
        Vec3 rel = vel.subtract(tgtMps.scale(1.0 / 20.0));
        if (rel.lengthSqr() > 1.0e-8 && dist > 1.0e-6) {
            rear = Math.acos(clamp(rel.normalize().dot(los.scale(1.0 / dist))));
            if (!Double.isFinite(rear)) rear = 0.0;
        }
        boolean lock = trueTarget != null && dist < 1.0e7 && Double.isFinite(dist);
        double speed = vel.length();
        double lat = MissileDynamics.availableG(missile, MissileFlightProfiles.forEntity(missile),
                speed, snap.phase == SurfacePassSnap.TERMINAL, SeekerGLimit.isAi(missile));
        boolean strict = missile instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity;
        if (strict) {
            var tag = missile.getPersistentData();
            if (tag.contains("lmur_previous_dist")) snap.previousDist = tag.getDouble("lmur_previous_dist");
        }
        SurfacePass.advance(snap, now, missile.tickCount, shaping, lock, targetId, dist, rear, speed, lat, strict);
        if (strict) missile.getPersistentData().putDouble("lmur_previous_dist", snap.previousDist);
        save(missile, snap);
        return snap.phase == SurfacePassSnap.MISSED;
    }

    private static SurfacePassSnap load(Entity missile) {
        CompoundTag tag = missile.getPersistentData();
        SurfacePassSnap snap = new SurfacePassSnap();
        snap.phase = tag.getInt(NBT_PHASE);
        snap.minDist = tag.contains(NBT_MIN) ? tag.getDouble(NBT_MIN) : -1.0;
        snap.recede = tag.getInt(NBT_RECEDE);
        snap.stamp = tag.contains(NBT_STAMP) ? tag.getLong(NBT_STAMP) : Long.MIN_VALUE;
        snap.targetId = tag.getLong(NBT_TARGET);
        return snap;
    }

    private static void save(Entity missile, SurfacePassSnap snap) {
        CompoundTag tag = missile.getPersistentData();
        tag.putInt(NBT_PHASE, snap.phase);
        tag.putDouble(NBT_MIN, snap.minDist);
        tag.putInt(NBT_RECEDE, snap.recede);
        tag.putLong(NBT_STAMP, snap.stamp);
        tag.putLong(NBT_TARGET, snap.targetId);
    }

    private static double clamp(double v) {
        return Math.max(-1.0, Math.min(1.0, v));
    }
}
