package com.yourname.radaraddon.eo;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** Immutable server-authorized launch snapshot; an empty target never means acquire a nearby radar lock. */
public record WeaponLaunchContext(UUID operator, BlockPos station, WeaponSeekerMode mode,
        OpticalTargetRef target, Vec3 aim, Vec3 targetVelocity, long observedTick,
        UUID laserSourceId, int laserCode, int configVersion, boolean podCue) {
    public WeaponLaunchContext(UUID operator, BlockPos station, WeaponSeekerMode mode,
            OpticalTargetRef target, Vec3 aim, Vec3 targetVelocity, long observedTick,
            UUID laserSourceId, int laserCode, int configVersion) {
        this(operator, station, mode, target, aim, targetVelocity, observedTick, laserSourceId, laserCode, configVersion, false);
    }
    public WeaponLaunchContext withPodCue() {
        return new WeaponLaunchContext(operator, station, mode, target, aim, targetVelocity,
                observedTick, laserSourceId, laserCode, configVersion, true);
    }
    public WeaponLaunchContext {
        station = station == null ? null : station.immutable();
        mode = mode == null ? WeaponSeekerMode.VISIBLE : mode;
        if (!finite(aim) || !finite(targetVelocity)) throw new IllegalArgumentException("nonfinite launch observation");
        if (targetVelocity == null) targetVelocity = Vec3.ZERO;
        if (laserCode < 0 || laserCode > 9999 || configVersion < 1) throw new IllegalArgumentException("invalid seeker preset");
    }
    private static boolean finite(Vec3 p) { return p == null || Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z); }
    public CompoundTag save() {
        CompoundTag n = new CompoundTag();
        n.putInt("version", 2); n.putBoolean("podCue", podCue); n.putString("mode", mode.name()); n.putInt("config", configVersion);
        if (operator != null) n.putUUID("operator", operator);
        if (station != null) n.putLong("station", station.asLong());
        if (target != null) n.put("target", target.save());
        if (aim != null) { n.putDouble("x", aim.x); n.putDouble("y", aim.y); n.putDouble("z", aim.z); }
        n.putDouble("vx", targetVelocity.x); n.putDouble("vy", targetVelocity.y); n.putDouble("vz", targetVelocity.z);
        n.putLong("tick", observedTick); n.putInt("code", laserCode);
        if (laserSourceId != null) n.putUUID("laser", laserSourceId);
        return n;
    }
    public static WeaponLaunchContext load(CompoundTag n) {
        if (n == null || n.getInt("version") < 1 || n.getInt("version") > 2) return null;
        try {
            return new WeaponLaunchContext(n.hasUUID("operator") ? n.getUUID("operator") : null,
                    n.contains("station") ? BlockPos.of(n.getLong("station")) : null,
                    WeaponSeekerMode.valueOf(n.getString("mode")),
                    n.contains("target") ? OpticalTargetRef.load(n.getCompound("target")) : null,
                    n.contains("x") ? new Vec3(n.getDouble("x"), n.getDouble("y"), n.getDouble("z")) : null,
                    new Vec3(n.getDouble("vx"), n.getDouble("vy"), n.getDouble("vz")), n.getLong("tick"),
                    n.hasUUID("laser") ? n.getUUID("laser") : null, n.getInt("code"), n.getInt("config"), n.getInt("version") >= 2 && n.getBoolean("podCue"));
        } catch (RuntimeException invalid) { return null; }
    }
}

