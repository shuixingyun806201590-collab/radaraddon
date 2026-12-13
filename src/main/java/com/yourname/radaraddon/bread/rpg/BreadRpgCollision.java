package com.yourname.radaraddon.bread.rpg;

import java.util.function.Predicate;
import java.util.HashSet;
import java.util.Set;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.ProjectileImpactEvent;

/**
 * Handheld RPG continuous collision at the server's current ship poses. The whole movement segment is checked before
 * the arrow moves, independently of the rack-launch noclip / arming windows. Ship AABBs are only a broadphase: the
 * existing loaded-voxel DDA decides contact. No tickets, world generation, position pinning or hull rewind.
 */
public final class BreadRpgCollision {

    private BreadRpgCollision() {}

    /** Forge gets one event per candidate. A skipped entity must not hide a wall later in the same movement. */
    public static HitResult sweepWithEvents(AbstractArrow rocket, Predicate<Entity> canHit) {
        Set<Entity> skipped = new HashSet<>();
        while (rocket.isAlive()) {
            HitResult hit = sweep(rocket, entity -> !skipped.contains(entity) && canHit.test(entity));
            if (hit == null) return null;
            ProjectileImpactEvent event = new ProjectileImpactEvent(rocket, hit);
            if (MinecraftForge.EVENT_BUS.post(event)) return null;
            switch (event.getImpactResult()) {
                case SKIP_ENTITY -> {
                    if (hit instanceof EntityHitResult entityHit) {
                        skipped.add(entityHit.getEntity());
                        continue;
                    }
                    return hit;
                }
                case STOP_AT_CURRENT_NO_DAMAGE -> {
                    Vec3 at = hit.getLocation();
                    rocket.setPos(at.x, at.y, at.z);
                    rocket.discard();
                    return null;
                }
                case DEFAULT, STOP_AT_CURRENT -> { return hit; }
            }
        }
        return null;
    }

    /**
     * Nearest solid world / ship block. A ship hit has a world-space location and ship-local block position AND face.
     * Muzzle checks pass null/false: a wall on the shooter's own deck must still prevent spawning behind that wall.
     */
    public static BlockHitResult clipBlocks(ServerLevel level, Vec3 from, Vec3 to,
                                            Entity projectile, boolean skipOwn) {
        if (!VsPhysics.isLiveLevel(level) || !finite(from) || !finite(to)) return null;
        BlockHitResult best = WorldShipRayClip.clipWorldBlock(level, from, to);
        double bestSq = best == null ? Double.POSITIVE_INFINITY : from.distanceToSqr(best.getLocation());
        for (Object ship : VsPhysics.rayShips(level, from, to)) {
            if (VsPhysics.knownElsewhere(level, ship)) continue;
            long id = VsPhysics.shipId(ship);
            if (id == 0L || id == -1L || (skipOwn && BreadRpgFlight.isOwnShip(projectile, id))) continue;
            BlockHitResult hit = WorldShipRayClip.clipShipBlock(level, id, from, to);
            if (hit == null) continue;
            double d = from.distanceToSqr(hit.getLocation());
            if (d < bestSq) {
                best = hit;
                bestSq = d;
            }
        }
        return best;
    }

    /** Nearest valid block or entity on this exact tick's flight segment. Server authority; clients only animate. */
    public static HitResult sweep(AbstractArrow rocket, Predicate<Entity> canHit) {
        if (!rocket.isAlive() || !(rocket.level() instanceof ServerLevel level) || !VsPhysics.isLiveLevel(level)) {
            return null;
        }
        Vec3 from = rocket.position();
        Vec3 velocity = rocket.getDeltaMovement();
        Vec3 to = from.add(velocity);
        if (!finite(from) || !finite(to) || velocity.lengthSqr() < 1.0e-12) return null;
        HitResult best = clipBlocks(level, from, to, rocket, true);
        double bestSq = best == null ? Double.POSITIVE_INFINITY : from.distanceToSqr(best.getLocation());
        // Create entities are not pickable; trace their actual ERA cells, not an entity AABB or their old build cells.
        var panel = com.yourname.radaraddon.contraption.weapon.ContraptionPanels.clip(rocket, from, to);
        if (panel != null && from.distanceToSqr(panel.getLocation()) < bestSq) {
            best = panel;
            bestSq = from.distanceToSqr(panel.getLocation());
        }
        AABB search = rocket.getBoundingBox().expandTowards(velocity).inflate(1.0);
        for (Entity entity : level.getEntities(rocket, search, canHit)) {
            // A VS proxy's empty AABB must never beat its actual hull; ship blocks were already traced above.
            if (BreadMissileVsSafety.isVsCollider(entity)) continue;
            AABB box = entity.getBoundingBox().inflate(0.3);
            Vec3 at = box.contains(from) ? from : box.clip(from, to).orElse(null);
            if (at == null) continue;
            EntityHitResult hit = new EntityHitResult(entity, at);
            if (BreadRpgFlight.ignoreImpact(rocket, hit)) continue;
            double d = from.distanceToSqr(at);
            // A solid block wins an exact tie. Comparing in world coordinates is essential for ship hits.
            if (d < bestSq) {
                best = hit;
                bestSq = d;
            }
        }
        return best;
    }

    private static boolean finite(Vec3 point) {
        return point != null && Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z);
    }
}
