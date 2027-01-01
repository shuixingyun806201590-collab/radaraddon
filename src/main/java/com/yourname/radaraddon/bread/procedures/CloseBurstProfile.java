package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.cannon.ManpadsLauncherOps;
import net.minecraft.nbt.CompoundTag;

/** The launch source is persisted on the round. Old rounds without a marker keep their original profile. */
enum CloseBurstProfile {
    STANDARD(16f, 18, 90, 60),
    PORTABLE(2.5f, 7.5, 32, 18);

    final float power;
    final double radius;
    final int damage, shakeTicks;

    CloseBurstProfile(float power, double radius, int damage, int shakeTicks) {
        this.power = power;
        this.radius = radius;
        this.damage = damage;
        this.shakeTicks = shakeTicks;
    }

    static CloseBurstProfile of(CompoundTag tag) {
        return tag.getBoolean(ManpadsLauncherOps.NBT_MANPADS) ? PORTABLE : STANDARD;
    }

    double damageAt(double distance) {
        if (this == STANDARD) return damage;
        double t = Math.max(0, Math.min(1, (distance - 1.5) / (radius - 1.5)));
        return damage * (1 - t * t * (3 - 2 * t));
    }
}
