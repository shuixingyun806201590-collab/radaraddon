package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.CampaignSavedData;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.UUID;

/** The real grenade adapter: hostile identity, loaded-only collision forecast, friendly safety, then one native entity. */
public final class SoldierGrenadeThrow {
    private SoldierGrenadeThrow() {}

    public static LivingEntity target(ServerLevel level, SoldierMob thrower, UUID id) {
        Entity entity = id == null ? null : level.getEntity(id);
        if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.level() != level
                || living.isSpectator() || living.isPassenger() || protectedBody(thrower, living)) return null;
        if (living instanceof ServerPlayer player && (player.isCreative()
                || CampaignIntel.playerShip(player) != 0 || CampaignIntel.exempt(CampaignSavedData.get(level), player))) return null;
        return living;
    }

    /** Only the same combatants the rifle is permitted to shoot. Pets, crew and fake players are protected too. */
    static boolean protectedBody(SoldierMob thrower, Entity entity) {
        if (entity == thrower || entity instanceof net.minecraftforge.common.util.FakePlayer || entity.isAlliedTo(thrower)) return true;
        if (entity instanceof Player player && (player.isCreative() || player.isSpectator())) return true;
        return !SoldierSide.hittable(thrower.side(), entity instanceof Player,
                entity instanceof SoldierBody body ? body.side() : SoldierSide.NONE);
    }

    /** Model-space hand at the exact release keyframe, transformed by the soldier's real body yaw. */
    public static Vec3 releasePoint(SoldierMob thrower) {
        double yaw = Math.toRadians(thrower.yBodyRot), c = Math.cos(yaw), s = Math.sin(yaw);
        return thrower.position().add(-c * SoldierGrenadePose.RELEASE_HAND_X + s * SoldierGrenadePose.RELEASE_HAND_Z,
                SoldierGrenadePose.RELEASE_HAND_Y,
                -s * SoldierGrenadePose.RELEASE_HAND_X - c * SoldierGrenadePose.RELEASE_HAND_Z);
    }

    /** observedChest comes from an actual own sighting; never follows a hidden target through a wall. */
    public static SoldierGrenadePlan plan(ServerLevel level, SoldierMob thrower, LivingEntity target, Vec3 observedChest) {
        if (target == null || !SoldierGrenadeWorld.finite(observedChest)) return null;
        Vec3 aim = observedChest.add(0, -target.getBbHeight() * 0.62 + 0.1, 0);
        return arc(level, thrower, aim, false);
    }

    static SoldierGrenadePlan arc(ServerLevel level, SoldierMob thrower, Vec3 aim, boolean smoke) {
        return arc(level,thrower,aim,smoke,false);
    }
    static SoldierGrenadePlan room(ServerLevel level,SoldierMob thrower,Vec3 aim){
        return arc(level,thrower,aim,false,thrower.hasFlash());
    }
    private static SoldierGrenadePlan arc(ServerLevel level,SoldierMob thrower,Vec3 aim,boolean smoke,boolean flash){
        return arc(level,thrower,aim,smoke,flash,0);
    }
    static SoldierGrenadePlan bundle(ServerLevel level,SoldierMob thrower,Vec3 aim,long ship){
        return ship<=0?null:arc(level,thrower,aim,false,false,ship);
    }
    private static SoldierGrenadePlan arc(ServerLevel level,SoldierMob thrower,Vec3 aim,boolean smoke,boolean flash,long ship){
        Vec3 from = releasePoint(thrower);
        double dx = aim.x - from.x, dz = aim.z - from.z, horizontal = Math.hypot(dx, dz);
        if (flash && (horizontal<2 || horizontal>16) || ship==0 && !flash && !smoke && !SoldierGrenadeRules.range(Math.hypot(aim.x - thrower.getX(), aim.z - thrower.getZ()), aim.y - thrower.getY())
                || !SoldierGrenadeWorld.loaded(level, from, aim, SoldierGrenadeWorld.FLIGHT_GUARD)
                || !smoke && !SoldierGrenadeWorld.loaded(level, aim, aim, SoldierGrenadeWorld.BLAST_GUARD)) return null;
        WorldShipRayHit hand = SoldierGrenadeWorld.clip(level, thrower.getEyePosition(), from);
        if (hand == null || !hand.miss() || !level.noCollision(new AABB(from.x - 0.125, from.y - 0.125, from.z - 0.125,
                from.x + 0.125, from.y + 0.125, from.z + 0.125))) return null;
        List<LivingEntity> bodies = level.getEntitiesOfClass(LivingEntity.class, new AABB(from, aim).inflate(12),
                body -> body.isAlive() && !body.isSpectator());
        if (bodies.size() > SoldierGrenadeRules.MAX_BODIES || !flash && !smoke && !safeBlast(thrower, aim, bodies,ship!=0)) return null;
        for (int high = 0; high < 2; high++) {
            double[] lob = SoldierGrenadeBallistics.lob(horizontal, aim.y - from.y, high != 0);
            if (lob == null || smoke && lob[2] >= SoldierSmokeThrow.FUSE) continue;
            Vec3 velocity = new Vec3(dx / horizontal * lob[0], lob[1], dz / horizontal * lob[0]);
            Vec3 landing = forecast(level, thrower, from, velocity, aim, bodies, smoke, flash,ship);
            if (landing != null) return new SoldierGrenadePlan(from, velocity, landing, aim);
        }
        return null;
    }

    private static Vec3 forecast(ServerLevel level, SoldierMob thrower, Vec3 from, Vec3 initial,
                                 Vec3 aim, List<LivingEntity> bodies, boolean smoke, boolean flash,long ship) {
        Vec3 position = from, velocity = initial;
        for (int tick = 1; tick <= SoldierGrenadeBallistics.MAX_FLIGHT; tick++) {
            Vec3 to = position.add(velocity);
            WorldShipRayHit block = SoldierGrenadeWorld.clip(level, position, to);
            if (block == null) return null;
            // Air-only solve: a water/lava column changes native drag. Refuse it rather than promising a false landing.
            var fluid = WorldShipRayClip.clipFluid(level, position, to);
            // clipFluid uses null for no fluid; loaded() above already guards unavailable chunks.
            if (fluid != null && fluid.getType() != HitResult.Type.MISS) return null;
            Vec3 contact = block.miss() ? null : block.location();
            double nearest = contact == null ? Double.POSITIVE_INFINITY : position.distanceToSqr(contact);
            for (LivingEntity body : bodies) {
                if (body == thrower) continue; // native Projectile ignores its owner until it has left the owner's box
                boolean protect = protectedBody(thrower, body);
                AABB box = body.getBoundingBox().inflate((double) 0.3F);
                Vec3 entityContact = box.contains(position) ? position : box.clip(position, to).orElse(null);
                if (protect) {
                    Vec3 movement = prediction(body, tick);
                    // Current and swept next positions: a friendly crossing the arc cancels the throw.
                    AABB swept = box.expandTowards(movement).inflate(0.2);
                    // AABB.clip only reports an entering face. A segment already inside the swept body is unsafe too.
                    if (swept.contains(position) || swept.clip(position, to).isPresent()) return null;
                }
                if (entityContact != null && position.distanceToSqr(entityContact) < nearest) {
                    if (protect) return null;
                    contact = entityContact;
                    nearest = position.distanceToSqr(contact);
                }
            }
            if (contact != null) {
                if(ship!=0)return block.shipId()==ship && block.blockPos()!=null && contact==block.location()
                        && SoldierGrenadeWorld.loaded(level,contact,contact,SoldierGrenadeWorld.BLAST_GUARD)
                        && safeBlast(thrower,contact,bodies,true)?contact:null;
                if (smoke) return tick < SoldierSmokeThrow.FUSE && contact.distanceToSqr(aim) < 6.25
                        && contact.distanceToSqr(from) > 16 ? contact : null;
                if (Math.hypot(contact.x - aim.x, contact.z - aim.z) > SoldierGrenadeRules.LAND_TOLERANCE
                        || Math.abs(contact.y - aim.y) > SoldierGrenadeRules.LAND_TOLERANCE
                        || !flash && from.distanceToSqr(contact) < SoldierGrenadeRules.MIN_RANGE * SoldierGrenadeRules.MIN_RANGE
                        || !SoldierGrenadeWorld.loaded(level, contact, contact, SoldierGrenadeWorld.BLAST_GUARD)
                        || !flash && !safeBlast(thrower, contact, bodies,false)) return null;
                return contact;
            }
            position = to;
            velocity = velocity.scale(SoldierGrenadeBallistics.DRAG).add(0, -SoldierGrenadeBallistics.GRAVITY, 0);
        }
        return null; // no solid landing/contact before the fuse reserve expires
    }

    private static Vec3 prediction(LivingEntity body, int ticks) {
        Vec3 v = body.getDeltaMovement();
        if (!SoldierGrenadeWorld.finite(v)) return Vec3.ZERO;
        double length = v.length();
        if (length > 0.8) v = v.scale(0.8 / length);
        return v.scale(Math.min(SoldierGrenadeBallistics.FUSE, Math.max(0, ticks)));
    }

    private static boolean safeBlast(SoldierMob thrower, Vec3 point, List<LivingEntity> bodies,boolean bundle) {
        double radiusSq = Math.pow(SoldierGrenadeRules.FRIEND_SAFE + 1.5, 2); // also clear the rebound envelope
        for (LivingEntity body : bodies) {
            if (!protectedBody(thrower, body)) continue;
            Vec3 at = body.position().add(0, body.getBbHeight() * 0.5, 0);
            Vec3 next = at.add(prediction(body, SoldierGrenadeBallistics.FUSE));
            if (SoldierGrenadeRules.segmentDistanceSq(point.x, point.y, point.z,
                    at.x, at.y, at.z, next.x, next.y, next.z) < (bundle?(body==thrower?9:16):radiusSq)) return false;
        }
        return true;
    }

    public static boolean toss(ServerLevel level, SoldierMob thrower, SoldierGrenadePlan plan) {
        return toss(level, thrower, plan, false);
    }

    static boolean toss(ServerLevel level, SoldierMob thrower, SoldierGrenadePlan plan, boolean smoke) {
        if (plan == null || SoldierContent.GRENADE == null || !thrower.isAlive()) return false;
        SoldierGrenadeEntity grenade = new SoldierGrenadeEntity(level, thrower);
        if (smoke) grenade.asSmoke();
        grenade.setPos(plan.from.x, plan.from.y, plan.from.z);
        grenade.setDeltaMovement(plan.velocity);
        if (!level.addFreshEntity(grenade)) return false;
        level.playSound(null, plan.from.x, plan.from.y, plan.from.z, SoundEvents.SNOWBALL_THROW,
                thrower.side() == SoldierSide.ENEMY ? SoundSource.HOSTILE : SoundSource.NEUTRAL, 0.8f, 0.85f);
        return true;
    }
}
