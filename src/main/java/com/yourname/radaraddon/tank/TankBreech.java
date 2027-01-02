package com.yourname.radaraddon.tank;

import net.minecraft.world.phys.Vec3;

/** Firing cooldown, elevation clamp, and active ammo selection for a tank main gun. */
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

    float elevation() {
        return demand;
    }

    void aim(Vec3 local) {
        double raw = Math.toDegrees(Math.atan2(local.y, local.horizontalDistance()));
        limited = raw > spec.maxPitch() + 1e-5 || raw < spec.minPitch() - 1e-5;
        demand = (float) Math.max(spec.minPitch(), Math.min(spec.maxPitch(), raw));
        pitch = elevation();
    }

    TankReloadSnapshot snapshot(boolean obstructed) {
        double progress = 1 - ticks / (double) spec.reloadTicks();
        return new TankReloadSnapshot(progress, ticks == 0 ? selected : null, selected, 0,
                limited || obstructed, ticks / 20f);
    }
}
