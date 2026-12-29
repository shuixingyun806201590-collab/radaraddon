package com.yourname.radaraddon.tank;

import net.minecraft.world.phys.Vec3;

/** Single authoritative breech clock. The block owns the actual round until fire or ejection. */
final class TankBreech {
    final TankGunSpec spec;
    TankAmmoKind selected = TankAmmoKind.APFSDS;
    int ticks;
    float pitch;
    float demand;
    boolean limited;
    double measuredRange;

    TankBreech(TankGunSpec spec) {
        this.spec = spec;
    }

    boolean select(TankAmmoKind kind) {
        if (kind == null || !kind.allowed(spec.caliber())) return false;
        selected = kind;
        return true;
    }

    void load() { ticks = spec.reloadTicks(); }
    boolean step() { return ticks > 0 && --ticks == 0; }

    /** During the lift/ram stroke the carousel gun returns to its loading angle. */
    float elevation() {
        if (spec.caliber() != 125 || ticks < 31 || ticks > 110) return demand;
        float blend = Math.min(1, Math.min(110 - ticks, ticks - 31) / 12f);
        return demand + (3 - demand) * blend;
    }

    void aim(Vec3 local) {
        double raw = Math.toDegrees(Math.atan2(local.y, local.horizontalDistance()));
        limited = raw > spec.maxPitch() + 1e-5 || raw < spec.minPitch() - 1e-5;
        demand = (float) Math.max(spec.minPitch(), Math.min(spec.maxPitch(), raw));
        pitch = elevation();
    }

    TankReloadSnapshot snapshot(TankAmmoKind round, int spares, boolean obstructed) {
        boolean empty = round == null;
        double progress = empty ? 0 : 1 - ticks / (double) spec.reloadTicks();
        return new TankReloadSnapshot(progress, ticks == 0 ? round : null, selected, spares,
                limited || obstructed, empty ? 0 : ticks / 20f);
    }
}
