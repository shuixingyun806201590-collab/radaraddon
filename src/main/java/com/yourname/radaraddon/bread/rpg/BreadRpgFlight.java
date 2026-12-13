package com.yourname.radaraddon.bread.rpg;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.OwnShipGuard;
import com.yourname.radaraddon.bread.entity.Portableantitankrockettanshe2Entity;
import com.yourname.radaraddon.bread.entity.PortableantitankrockettansheEntity;
import com.yourname.radaraddon.combat.MunitionFlightBudget;
import com.yourname.radaraddon.item.LaserPointerOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Handheld RPG launch identity and collision exemptions. No rack ejection or blanket launch grace period. */
public final class BreadRpgFlight {
    private BreadRpgFlight() {}

    public static boolean isRocket(Entity entity) {
        return entity instanceof PortableantitankrockettansheEntity
                || entity instanceof Portableantitankrockettanshe2Entity;
    }

    /** Only the ship fixed at launch and its connected assembly are own; an impact never infers a launch ship. */
    public static boolean isOwnShip(Entity projectile, long hitShip) {
        if (projectile == null || hitShip == 0L) return false;
        long launch = projectile.getPersistentData().getLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP);
        if (launch == 0L) return false;
        long[] group = projectile.level() instanceof ServerLevel level
                ? BreadMissileVsSafety.launchGroup(level, launch) : null;
        return OwnShipGuard.ownHull(hitShip, launch, 0L, group);
    }

    /** Actual owner / shared mount / own hull only. VS proxy entities defer to the real voxel sweep. */
    public static boolean ignoreImpact(Entity projectile, HitResult hit) {
        if (!isRocket(projectile) || hit == null || hit.getType() == HitResult.Type.MISS) return false;
        if (hit instanceof EntityHitResult entityHit) {
            Entity target = entityHit.getEntity();
            Entity owner = projectile instanceof Projectile round ? round.getOwner() : null;
            if (owner != null && (target == owner || target.getRootVehicle() == owner.getRootVehicle())) return true;
            // A ship proxy's bounding box is not solid: another hull or a wall inside it still has to be tested.
            if (BreadMissileVsSafety.isVsCollider(target)) return true;
            Object ship = storageShip(projectile.level(), target.blockPosition());
            return isOwnShip(projectile, VsPhysics.shipId(ship));
        }
        if (hit instanceof BlockHitResult blockHit) {
            // The block id is local for a VS hit even though its hit location is world-space. Never use the latter
            // to guess ownership: a world wall inside a launch ship's empty AABB remains a world wall.
            Object ship = storageShip(projectile.level(), blockHit.getBlockPos());
            return isOwnShip(projectile, VsPhysics.shipId(ship));
        }
        return false;
    }

    /**
     * Called after shoot/setPos, before addFreshEntity. Records the actual muzzle point, then adds platform point
     * velocity exactly once. Unlike RackVsLaunch this neither moves the muzzle forward nor enables no-physics.
     */
    public static void prepare(AbstractArrow rocket, Player shooter) {
        if (!isRocket(rocket) || shooter == null || !(rocket.level() instanceof ServerLevel level)
                || !VsPhysics.isLiveLevel(level)) return;
        CompoundTag tag = rocket.getPersistentData();
        if (tag.contains(BreadMissileVsSafety.NBT_SPAWN_X) && tag.getBoolean(BreadMissileVsSafety.NBT_INERTIA)) return;

        Vec3 from = rocket.position();
        // Stamp before any shared Join/safety hook: ground launches must stay ground launches near an enemy ship.
        tag.putDouble(BreadMissileVsSafety.NBT_SPAWN_X, from.x);
        tag.putDouble(BreadMissileVsSafety.NBT_SPAWN_Y, from.y);
        tag.putDouble(BreadMissileVsSafety.NBT_SPAWN_Z, from.z);
        tag.remove(BreadMissileVsSafety.NBT_CTX_LATE);
        Object platform = launchPlatform(shooter);
        long shipId = VsPhysics.shipId(platform);
        tag.putLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP, shipId);
        if (shipId != 0L) {
            int iff = IffRegistry.get(level, shipId);
            if (iff != 0) tag.putInt(LaserPointerOps.NBT_LAUNCH_IFF, iff);
        }

        Vec3 muzzle = rocket.getDeltaMovement();
        Vec3 velocity = VsPhysics.pointVelocity(platform, from);
        Vec3 inherited = finite(velocity) ? velocity.scale(1.0 / 20.0) : Vec3.ZERO;
        rocket.setDeltaMovement(muzzle.add(inherited));
        rocket.hasImpulse = true;
        tag.putDouble(BreadMissileVsSafety.NBT_VS_SPD, inherited.length());
        Vec3 axis = muzzle.lengthSqr() > 1.0e-10 ? muzzle.normalize() : shooter.getLookAngle();
        tag.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DX, axis.x);
        tag.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DY, axis.y);
        tag.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DZ, axis.z);
        // The global impact event still calls applyLaunchInertia: this prevents its .55-block forward nudge.
        tag.putBoolean(BreadMissileVsSafety.NBT_INERTIA, true);
        MunitionFlightBudget.resetLaunch(rocket);
    }

    private static Object launchPlatform(Player shooter) {
        // A true VS riding association also covers world-coordinate seats whose rider is not onGround.
        Object mounted = VsPhysics.mountedShip(shooter);
        if (mounted != null) return mounted;
        Object candidate = VsPhysics.entityShip(shooter);
        if (candidate != null && confirmedPlatform(shooter, candidate)) return candidate;
        // Seat positions can be ship-local. The fallback requires a storage claim, not a world bounding box.
        for (Entity at = shooter; at != null; at = at.getVehicle()) {
            Object ship = storageShip(shooter.level(), at.blockPosition());
            if (ship != null) return ship;
        }
        return null;
    }

    private static boolean confirmedPlatform(Player shooter, Object candidate) {
        if (VsPhysics.knownElsewhere(shooter.level(), candidate)) return false;
        long id = VsPhysics.shipId(candidate);
        if (id == 0L) return false;
        for (Entity at = shooter; at != null; at = at.getVehicle()) {
            Object stored = storageShip(shooter.level(), at.blockPosition());
            if (VsPhysics.shipId(stored) == id) return true;
        }
        // VsEntityShip can fall back to shipAt(world position). Require a real supporting voxel so standing on
        // ground beside a ship cannot turn that target into an immune launch hull.
        if (!shooter.onGround()) return false;
        Vec3 feet = shooter.position();
        return WorldShipRayClip.clipShipBlock(shooter.level(), id,
                feet.add(0.0, 0.1, 0.0), feet.add(0.0, -0.3, 0.0)) != null;
    }

    private static Object storageShip(Level level, BlockPos pos) {
        Object ship = VsPhysics.shipAt(level, pos);
        if (ship == null || VsPhysics.knownElsewhere(level, ship)) return null;
        if (VsPhysics.isShipyardBlock(level, pos)) return ship;
        AABB local = VsPhysics.localBounds(ship);
        return local != null && local.contains(Vec3.atCenterOf(pos)) ? ship : null;
    }

    private static boolean finite(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }
}
