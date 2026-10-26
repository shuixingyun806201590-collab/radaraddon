package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.munitions.big_cannon.CannonMissileProjectile;
import com.yourname.radaraddon.munitions.big_cannon.GuidedShellProjectile;
import com.yourname.radaraddon.munitions.rocket.HeavyRocketProjectile;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;

/**
 * Which flying munitions a camera may follow, and what to call them. Shared by the weapon camera (client) and the
 * observer's munition follow (server): no client classes, the same answer on both sides.
 */
public final class ChaseableMunitions {
    private ChaseableMunitions() {}

    public static boolean isChaseable(Entity e) {
        if (e == null || !e.isAlive() || e.isRemoved()) return false;
        if (e instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity om) {
            byte g = om.getPersistentData().getByte(
                    com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_GUIDE);
            return g == (byte) com.yourname.radaraddon.ordnance.OrdinanceKind.GUIDE_LASER.ordinal();
        }
        if (e instanceof CannonMissileProjectile) return true;
        if (e instanceof GuidedShellProjectile) return true;
        if (e instanceof HeavyRocketProjectile) return true;
        String n = e.getClass().getSimpleName().toLowerCase();
        if (n.contains("missile") || n.contains("rocket") || n.contains("guided")
                || n.contains("jdam") || n.contains("bomb") || n.contains("tanshe")
                || n.contains("cruise") || n.contains("agm") || n.contains("arm")
                || n.contains("penetrat") || n.contains("antitank")) {
            return e instanceof Projectile || n.contains("tanshe");
        }
        return false;
    }

    public static String munitionLabel(Entity e) {
        if (e instanceof CannonMissileProjectile) return "炮射导弹";
        if (e instanceof GuidedShellProjectile) return "制导炮弹";
        if (e instanceof HeavyRocketProjectile) return "重型火箭";
        return e.getName().getString();
    }
}
