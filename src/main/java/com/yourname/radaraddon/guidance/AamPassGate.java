package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.guidance.aam.AamKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 空空/舰空过靶存档。键和 {@code radaraddon_overshoot}、对地过靶分开。
 */
public final class AamPassGate {

    public static final String NBT_PHASE = "radaraddon_aam_phase";
    public static final String NBT_MIN = "radaraddon_aam_min";
    public static final String NBT_RECEDE = "radaraddon_aam_recede";
    public static final String NBT_STAMP = "radaraddon_aam_stamp";
    public static final String NBT_TARGET = "radaraddon_aam_target";

    private AamPassGate() {}

    public static boolean suppress(Entity missile, Vec3 trueTarget, Vec3 targetVel, boolean shaping, long targetId) {
        if (missile == null || !AamKind.fromEntity(missile).isAam()) return false;
        long now = missile.level() != null ? missile.level().getGameTime() : missile.tickCount;
        AamPassSnap snap = load(missile);
        if (snap.phase == AamPassSnap.MISSED && (targetId == 0L || targetId == snap.targetId)) return true;
        Vec3 pos = com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile);
        Vec3 vel = com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(missile);
        if (pos == null) pos = missile.position();
        if (vel == null) vel = Vec3.ZERO;
        Vec3 aim = trueTarget == null ? pos : trueTarget;
        Vec3 los = aim.subtract(pos);
        double dist = los.length();
        double rear = 0.0;
        Vec3 tgt = targetVel == null ? Vec3.ZERO : targetVel;
        Vec3 rel = vel.subtract(tgt.scale(1.0 / 20.0));
        if (rel.lengthSqr() > 1.0e-8 && dist > 1.0e-6) {
            double dot = rel.normalize().dot(los.scale(1.0 / dist));
            rear = Math.acos(Math.max(-1.0, Math.min(1.0, dot)));
            if (!Double.isFinite(rear)) rear = 0.0;
        }
        boolean lock = trueTarget != null && dist < 1.0e7 && Double.isFinite(dist);
        AamPass.advance(snap, now, missile.tickCount, shaping, lock, targetId, dist, rear);
        save(missile, snap);
        return snap.phase == AamPassSnap.MISSED;
    }

    private static AamPassSnap load(Entity missile) {
        CompoundTag tag = missile.getPersistentData();
        AamPassSnap snap = new AamPassSnap();
        snap.phase = tag.getInt(NBT_PHASE);
        snap.minDist = tag.contains(NBT_MIN) ? tag.getDouble(NBT_MIN) : -1.0;
        snap.recede = tag.getInt(NBT_RECEDE);
        snap.stamp = tag.contains(NBT_STAMP) ? tag.getLong(NBT_STAMP) : Long.MIN_VALUE;
        snap.targetId = tag.getLong(NBT_TARGET);
        return snap;
    }

    private static void save(Entity missile, AamPassSnap snap) {
        CompoundTag tag = missile.getPersistentData();
        tag.putInt(NBT_PHASE, snap.phase);
        tag.putDouble(NBT_MIN, snap.minDist);
        tag.putInt(NBT_RECEDE, snap.recede);
        tag.putLong(NBT_STAMP, snap.stamp);
        tag.putLong(NBT_TARGET, snap.targetId);
    }
}
