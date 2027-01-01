package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.cannon.ManpadsLauncherOps;
import net.minecraft.nbt.CompoundTag;

/** The launch source is persisted on the round. Old rounds without a marker keep their original profile. */
enum CloseBurstProfile {
    STANDARD(16f, 12, 45, 60),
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
        // The portable round still fades all the way to zero at its shorter range.
        return damage * (this == PORTABLE ? LegacyBlastFalloff.factor(distance, radius, 0)
                                          : LegacyBlastFalloff.factor(distance, radius));
    }
}
