package com.yourname.radaraddon.munition;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.rpg.BreadRpgFlight;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Ship-relative contact fuze for the cruise-missile arrows (bread 巡航导弹 and every fleet round; user 10-21: KH-38
 * and cruise missiles flew through VS ships). The arrow's own hit test clips prev->next against each ship frozen at its
 * current pose, so a hull that moved toward or across the missile this tick is not in that segment, and KH-38 /
 * pod-bound rounds have no target_ship so the radar sweep never runs for them. Here every loaded ship near the path is
 * clipped (real voxels, no empty AABB) along the path in that ship's frame: the start is shifted by the ship's motion
 * this tick, plus one tick of look-ahead. The hit goes back through the round's own onHitBlock, so the launch-ship,
 * decoy and arming guards there still decide.
 */
public final class HullContactFuze {
    private HullContactFuze() {}

    /** Ship motion above this per tick is a teleport, not flight: no shift. */
    static final double MAX_SHIP_STEP = 8.0;

    static final String NBT_LAST = "radaraddon_hull_fuze_at";

    /**
     * Every other arrow munition of ours (bread AAM/SAM/AGM/ARM/VLS, Spike, pod rockets, bombs, ordinance on the
     * legacy path), from the AbstractArrow tick RETURN mixin: the impact methods are protected there, so a contact
     * puts the round just before the hull and clears an AABB pass; the next arrow tick hits it through the round's
     * own impact code and guards. Once per contact, so a hit those guards cancel does not pin the round in place.
     */
    public static void afterArrowTick(AbstractArrow arrow) {
        if (arrow == null || arrow.level().isClientSide() || arrow.isRemoved()
                || BreadRpgFlight.isRocket(arrow)
                || arrow instanceof com.yourname.radaraddon.bread.entity.CruisemissiletansheEntity
                || !BreadMissileVsSafety.isRadaraddonEntity(arrow) || !BreadMissileVsSafety.isMunition(arrow)
                || BreadMissileVsSafety.isInGround(arrow)
                || com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(arrow)) {
            return;
        }
        long now = arrow.level().getGameTime();
        var tag = arrow.getPersistentData();
        if (tag.contains(NBT_LAST) && now - tag.getLong(NBT_LAST) < 4L) {
            return;
        }
        Vec3 vel = arrow.getDeltaMovement();
        if (vel.lengthSqr() < 1.0e-4) {
            return;
        }
        BlockHitResult hit = sweep(arrow);
        if (hit == null) {
            return;
        }
        tag.putLong(NBT_LAST, now);
        Vec3 at = hit.getLocation().subtract(vel.normalize().scale(0.5));
        arrow.setPos(at.x, at.y, at.z);
        BreadMissileVsSafety.clearAabbPass(arrow);
    }

    /** The first real hull contact on this tick's ship-relative path (plus one tick ahead), or null. Server only. */
    @Nullable
    public static BlockHitResult sweep(AbstractArrow missile) {
        if (missile == null || missile.isRemoved() || !(missile.level() instanceof ServerLevel level)
                || BreadRpgFlight.isRocket(missile)
                || !VsPhysics.isLiveLevel(level) || !BreadMissileVsSafety.isArmed(missile)) {
            return null;
        }
        Vec3 cur = missile.position();
        Vec3 prev = new Vec3(missile.xo, missile.yo, missile.zo);
        Vec3 vel = missile.getDeltaMovement();
        double sane = Math.max(16.0, vel.length() * 4.0 + 4.0);
        if (prev.distanceToSqr(cur) > sane * sane) {
            prev = cur;
        }
        Vec3 next = cur.add(vel);
        long launch = BreadMissileVsSafety.launchShipId(missile);
        // TC-2 rule 1: the launch ship's whole airframe / assembly group is transparent to the round.
        long[] own = BreadMissileVsSafety.launchGroup(level, launch);
        AABB near = new AABB(prev, next).inflate(MAX_SHIP_STEP + 1.0);
        WorldShipRayHit best = null;
        double bestSq = Double.POSITIVE_INFINITY;
        for (Object ship : VsPhysics.allShips(level)) {
            long id = VsPhysics.shipId(ship);
            AABB box = id <= 0L || id == launch || com.yourname.radaraddon.OwnShipGuard.ownHull(id, launch, 0L, own) ? null : VsPhysics.worldBounds(ship);
            if (box == null || !box.intersects(near)) {
                continue;
            }
            Vec3 step = VsPhysics.pointVelocity(ship, cur).scale(1.0 / 20.0);
            if (step.lengthSqr() > MAX_SHIP_STEP * MAX_SHIP_STEP) {
                step = Vec3.ZERO;
            }
            Vec3 from = prev.add(step);
            Vec3 to = next.subtract(step);
            if (!box.inflate(0.5).intersects(new AABB(from, to))) {
                continue;
            }
            WorldShipRayHit hit = WorldShipRayClip.clipShip(level, id, from, to);
            if (hit == null || hit.miss()) {
                continue;
            }
            double d = from.distanceToSqr(hit.location());
            if (d < bestSq) {
                bestSq = d;
                best = hit;
            }
        }
        return best == null ? null : best.toBlockHit();
    }
}

