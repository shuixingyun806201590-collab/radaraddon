package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.ordnance.OrdinanceKind;
import com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
import com.yourname.radaraddon.ordnance.OrdinanceWarhead;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** 指定船真实碰撞体素的高速扫掠结果与锚点近炸判定。 */
public final class ShipAimContact {

    private final long shipId;
    private final Vec3 worldLocation;
    private final Vec3 shipyardLocation;
    private final BlockPos shipyardBlock;

    public ShipAimContact(long shipId, Vec3 worldLocation, Vec3 shipyardLocation, BlockPos shipyardBlock) {
        this.shipId = shipId;
        this.worldLocation = worldLocation;
        this.shipyardLocation = shipyardLocation;
        this.shipyardBlock = shipyardBlock;
    }

    public long shipId() {
        return shipId;
    }

    public Vec3 worldLocation() {
        return worldLocation;
    }

    public Vec3 shipyardLocation() {
        return shipyardLocation;
    }

    public BlockPos shipyardBlock() {
        return shipyardBlock;
    }

    @Nullable
    public static ShipAimContact raycast(ServerLevel level, long shipId, Vec3 from, Vec3 to) {
        if (level == null || from == null || to == null || shipId == 0L) return null;
        WorldShipRayHit hit = WorldShipRayClip.clipShip(level, shipId, from, to);
        if (hit == null || hit.miss() || hit.kind() != WorldShipRayKind.SHIP) return null;
        Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
        if (ship == null) return null;
        Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(
                ship, hit.location().x, hit.location().y, hit.location().z);
        if (yard == null) return null;
        Vec3 yardDir = VS2ReflectionHelper.worldPosToShipyard(ship, to.x, to.y, to.z);
        if (yardDir != null) {
            yardDir = yardDir.subtract(yard);
            if (yardDir.lengthSqr() > 1.0e-8) yard = yard.add(yardDir.normalize().scale(0.02));
        }
        BlockPos block = BlockPos.containing(yard);
        return new ShipAimContact(shipId, hit.location(), yard, block);
    }

    @Nullable
    public static ShipAimContact sweep(ServerLevel level, Entity missile, long shipId) {
        if (level == null || missile == null || shipId == 0L) return null;
        Vec3 current = missile.position();
        Vec3 previous = new Vec3(missile.xo, missile.yo, missile.zo);
        Vec3 velocity = missile.getDeltaMovement();
        if (velocity == null) velocity = Vec3.ZERO;
        double sane = Math.max(16.0, velocity.length() * 4.0 + 4.0);
        double prevDistSqr = previous.distanceToSqr(current);
        boolean hasPrev = prevDistSqr > 1.0e-8 && prevDistSqr <= sane * sane;
        boolean hasNext = velocity.lengthSqr() > 1.0e-8;
        if (!hasPrev) previous = current;
        Vec3 next = hasNext ? current.add(velocity) : current;
        Object ship = VsPhysics.loadedShipById(level, shipId);
        Vec3 shipVel = ship == null ? null : VsPhysics.pointVelocity(ship, current);
        if (shipVel != null && finite(shipVel)) {
            Vec3 shipDelta = shipVel.scale(0.05);
            if (shipDelta.lengthSqr() <= 2500.0) {
                if (hasPrev) previous = previous.add(shipDelta);
                if (hasNext) next = next.subtract(shipDelta);
            }
        }
        return raycast(level, shipId, previous, next);
    }

    public static boolean placeAtDirectContact(ServerLevel level, Entity missile, long shipId) {
        ShipAimContact contact = sweep(level, missile, shipId);
        if (contact == null) return false;
        Vec3 p = contact.worldLocation;
        missile.setPos(p.x, p.y, p.z);
        return true;
    }

    /**
     * HE/防空引信只围绕仍然存在的真实锚点判最近距，不使用船体空 AABB。
     */
    public static boolean proximity(ServerLevel level, Entity missile, long shipId, double radius) {
        return proximityPoint(level, missile, shipId, radius) != null;
    }

    /**
     * TC-1: the closest approach (in the round's frame, on the target-relative path) when it is within {@code radius}
     * of the anchor, else null. The burst belongs there, not at the round's current position up to a tick earlier.
     */
    @Nullable
    public static Vec3 proximityPoint(ServerLevel level, Entity missile, long shipId, double radius) {
        if (level == null || missile == null || shipId == 0L || radius <= 0.0) return null;
        ShipAimAnchor anchor = ShipAimAnchor.load(missile, shipId);
        if (anchor == null) return null;
        Vec3 aim = anchor.world(level);
        if (aim == null || !anchor.isCollisionVoxel(level)) return null;
        Vec3 now = missile.position();
        Vec3 old = new Vec3(missile.xo, missile.yo, missile.zo);
        Vec3 vel = missile.getDeltaMovement();
        if (vel == null) vel = Vec3.ZERO;
        double sane = Math.max(16.0, vel.length() * 4.0 + 4.0);
        double prevDistSqr = old.distanceToSqr(now);
        boolean hasPrev = prevDistSqr > 1.0e-8 && prevDistSqr <= sane * sane;
        boolean hasNext = vel.lengthSqr() > 1.0e-8;
        if (!hasPrev) old = now;
        Vec3 next = hasNext ? now.add(vel) : now;
        // In the target's frame: a 4 b/t aircraft moves about one fuze radius per tick (user 10-21 pass-through).
        Vec3 step = VsPhysics.pointVelocity(VsPhysics.shipById(level, shipId), aim).scale(1.0 / 20.0);
        if (step.lengthSqr() <= 2500.0) {
            if (hasPrev) old = old.add(step);
            if (hasNext) next = next.subtract(step);
        }
        Vec3 closest = closestOnSegment(old, next, aim);
        return closest.distanceToSqr(aim) <= radius * radius ? closest : null;
    }

    /**
     * RF guidance deliberately uses measured positions and has no physical aim anchor. Its fuze may still sense a
     * real target voxel within the existing fuze radius. These three bounded rays only return a burst point; they
     * never save an anchor or change the guidance coordinates. Empty ship bounds are not collision evidence.
     */
    @Nullable
    public static Vec3 hullProximityPoint(ServerLevel level, Entity missile, long shipId, double radius) {
        if (level == null || missile == null || shipId == 0L || !Double.isFinite(radius) || radius <= 0.0
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || !com.yourname.radaraddon.BreadMissileVsSafety.fuzeTargetOk(missile, shipId)) return null;
        Object ship = VsPhysics.loadedShipById(level, shipId);
        Vec3 center = ship == null ? null : VsPhysics.worldPos(ship);
        Vec3 now = missile.position(), old = new Vec3(missile.xo, missile.yo, missile.zo);
        Vec3 vel = missile.getDeltaMovement();
        if (vel == null) vel = Vec3.ZERO;
        if (!finite(center) || !finite(now) || !finite(old) || !finite(vel)) return null;
        double sane = Math.max(16.0, vel.length() * 4.0 + 4.0);
        double prevDistSqr = old.distanceToSqr(now);
        boolean hasPrev = prevDistSqr > 1.0e-8 && prevDistSqr <= sane * sane;
        boolean hasNext = vel.lengthSqr() > 1.0e-8;
        if (!hasPrev) old = now;
        Vec3 next = hasNext ? now.add(vel) : now;
        Vec3 pointVelocity = VsPhysics.pointVelocity(ship, center);
        Vec3 step = pointVelocity == null ? Vec3.ZERO : pointVelocity.scale(1.0 / 20.0);
        if (finite(step) && step.lengthSqr() <= 2500.0) {
            if (hasPrev) old = old.add(step);
            if (hasNext) next = next.subtract(step);
        }
        Vec3 closest = closestOnSegment(old, next, center);
        Vec3 segment = next.subtract(old);
        double length = segment.length();
        Vec3 direction = length > 1.0e-6 ? segment.scale(1.0 / length) : Vec3.ZERO;
        double along = closest.subtract(old).dot(direction);
        for (double offset : new double[]{0.0, -2.0, 2.0}) {
            Vec3 p = old.add(direction.scale(Math.max(0.0, Math.min(length, along + offset))));
            Vec3 toward = center.subtract(p);
            double distance = toward.length();
            if (distance <= 1.0e-6) {
                // ShipHullRange's centre shortcut is not enough: the centre can be a hole in a real VS aircraft.
                if (WorldShipRayClip.hasCollisionVoxel(level, p, shipId)) return p;
                continue;
            }
            Vec3 end = p.add(toward.scale(Math.min(radius, distance) / distance));
            ShipAimContact contact = raycast(level, shipId, p, end);
            if (contact != null && p.distanceToSqr(contact.worldLocation) <= radius * radius) return p;
        }
        return null;
    }

    private static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z);
    }

    public static boolean isArmorPiercing(Entity missile) {
        if (missile instanceof OrdinanceMissileEntity ordinance) {
            return OrdinanceWarhead.noseOf(ordinance) == OrdinanceKind.NOSE_AP;
        }
        if (missile == null) return false;
        String name = missile.getClass().getName().toLowerCase();
        return name.contains("earthpenetrator") || name.contains("heavybombentity") || name.contains("highresistance")
                || name.contains("antitank") || name.contains("armor_pierc")
                || name.contains("armorpierc");
    }

    /**
     * Forge/VS 报出的命中若只落在目标船空 AABB，则继续飞；真实世界碰撞块绝不吞掉。
     */
    public static boolean isEmptyTargetAabbHit(ServerLevel level, HitResult hit, long targetShipId) {
        if (level == null || hit == null || targetShipId == 0L || hit.getType() == HitResult.Type.MISS) {
            return false;
        }
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
        BlockPos hitPos = null;
        if (hit instanceof BlockHitResult blockHit) {
            hitPos = blockHit.getBlockPos();
            var chunk = level.getChunkSource().getChunkNow(hitPos.getX() >> 4, hitPos.getZ() >> 4);
            if (chunk != null) {
                BlockState state = chunk.getBlockState(hitPos);
                if (!com.yourname.radaraddon.munitions.WeaponSolids.passesThrough(state)
                        && !state.getCollisionShape(level, hitPos).isEmpty()) {
                    return false;
                }
            }
        } else if (hit instanceof EntityHitResult entityHit) {
            // Only the ship's own empty collider box; a mob or player on the deck is a real hit (user 10-21: it
            // started a 12-tick noclip through the ship).
            if (!com.yourname.radaraddon.BreadMissileVsSafety.isVsCollider(entityHit.getEntity())) return false;
            hitPos = BlockPos.containing(entityHit.getEntity().position());
        }
        if (hitPos == null) return false;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, hitPos);
        if (ship != null && VS2ReflectionHelper.getShipId(ship) == targetShipId) return true;
        Object target = VS2ReflectionHelper.getLoadedShipById(level, targetShipId);
        net.minecraft.world.phys.AABB box = target != null ? VS2ReflectionHelper.getShipAABB(target) : null;
        Vec3 at = hit.getLocation();
        return box != null && at != null && box.inflate(0.75).contains(at);
    }

    private static Vec3 closestOnSegment(Vec3 a, Vec3 b, Vec3 point) {
        Vec3 ab = b.subtract(a);
        double lenSq = ab.lengthSqr();
        if (lenSq < 1.0e-12) return a;
        double t = point.subtract(a).dot(ab) / lenSq;
        t = Math.max(0.0, Math.min(1.0, t));
        return a.add(ab.scale(t));
    }
}

