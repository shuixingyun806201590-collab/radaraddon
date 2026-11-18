package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.entity.SmokelauncherammogoEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;

/**
 * SOLDIER-4B1: a soldier throws one of the mod's smoke rounds (SmokelauncherammogoEntity, as GroundSmokeWorld fires them: no
 * damage, no knockback, no pickup, fused to burst over the spot) at a spot on the ground. Released at eye height 0.6 blocks
 * toward the spot; the lob is SoldierSmoke.lob. Server thread; top-level class.
 */
public final class SoldierSmokeThrow {
    /** Release point: this far ahead of the eye toward the spot (keeps the round off the thrower's own box). */
    static final double AHEAD = 0.6;

    private SoldierSmokeThrow() {}

    /** True when the round is in the level (the squad's smoke gap starts then: SoldierSquad.released). */
    public static boolean toss(ServerLevel l, PathfinderMob thrower, double x, double y, double z) {
        Vec3 eye = thrower.getEyePosition();
        double hx = x - eye.x, hz = z - eye.z, d = Math.hypot(hx, hz);
        if (d < 1.5) return false;
        double ox = eye.x + hx / d * AHEAD, oz = eye.z + hz / d * AHEAD;
        double[] lob = SoldierSmoke.lob(d - AHEAD, y - eye.y);
        if (lob == null) {
            if (SoldierMob.DEBUG) RadarAddonMod.LOGGER.info("[Soldier] smoke by {}: no lob to {} {} {} ({} blocks)", thrower.getId(), x, y, z, d);
            return false;
        }
        double p = Math.toRadians(SoldierSmoke.PITCH);
        try {
            AbstractArrow round = new SmokelauncherammogoEntity(MianbaosModernwarfareModEntities.SMOKELAUNCHERAMMOGO.get(), thrower, l);
            round.setBaseDamage(0);
            round.setKnockback(0);
            round.pickup = AbstractArrow.Pickup.DISALLOWED;
            round.setPos(ox, eye.y, oz);
            round.shoot(hx / d * Math.cos(p), Math.sin(p), hz / d * Math.cos(p), (float) lob[0], 0f);
            round.getPersistentData().putInt("ai_smoke_life", (int) Math.min(120, Math.ceil(lob[1]) + 4));
            if (!l.addFreshEntity(round)) return false;
            if (SoldierMob.DEBUG) RadarAddonMod.LOGGER.info("[Soldier] smoke thrown by {} to {} {} {} (speed {}, {} ticks)", thrower.getId(), x, y, z, lob[0], lob[1]);
            return true;
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[Soldier] smoke by {} not thrown: {}", thrower.getId(), t.toString());
            return false;
        }
    }
}
