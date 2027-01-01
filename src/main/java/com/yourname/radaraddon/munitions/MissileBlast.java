package com.yourname.radaraddon.munitions;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Gameplay blast power and hull clearance are both in world blocks. Health is normalized to one. */
public final class MissileBlast {
    private MissileBlast() {}

    public static double reach(double power) {
        if (!(power > 0) || !Double.isFinite(power)) return 0;
        return Math.min(32, 5 + power);
    }

    public static double damage(double power, double distance) {
        double radius = reach(power);
        if (!(distance >= 0) || distance >= radius) return 0;
        // Even the lightest warhead defeats a direct hit. Fragments fade smoothly to zero.
        double lethal = Math.min(6, 1.5 + power * .2);
        if (distance <= lethal) return 1;
        double t = (radius - distance) / (radius - lethal);
        return t * t * (3 - 2 * t);
    }

    public static double hullDamage(double power, AABB bounds, Vec3 center) {
        return damage(power, Math.sqrt(bounds.distanceToSqr(center)));
    }
}
