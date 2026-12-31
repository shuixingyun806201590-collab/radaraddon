package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.combat.HitMarkerServer;
import com.yourname.radaraddon.destruction.WeaponDestruction;
import com.yourname.radaraddon.eo.OpticalLaserSources;
import com.yourname.radaraddon.sfx.hit.HitSfxProbe;
import com.yourname.radaraddon.sfx.hit.HitSfxRules;
import com.yourname.radaraddon.sfx.hit.HitSfxService;
import com.yourname.radaraddon.turret.TurretPen;
import com.yourname.radaraddon.turret.TurretPenResult;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Transient server state. Only an existing sight on the firing vehicle can update a live beam. */
final class TankShot {
    private final TankGunSpec spec;
    private final TankFlight path;
    private final UUID operator;
    private final BlockPos source;
    private final long shipId;
    private double mass;
    private int layers;
    private Vec3 lastTrace;

    TankShot(TankGunSpec spec, TankFlight path, UUID operator, BlockPos source, long shipId) {
        this.spec = spec;
        this.path = path;
        this.operator = operator;
        this.source = source;
        this.shipId = shipId;
        mass = spec.damageScale() * (path.kind == TankAmmoKind.ATGM ? 9 : path.kind == TankAmmoKind.HEATFS ? 6 : 8);
        lastTrace = path.position;
    }

    private Vec3 beam(ServerLevel level) {
        if (path.kind != TankAmmoKind.ATGM || path.age < TankFlight.IGNITION) return null;
        if (!(ExistingBlockEntities.get(level, source) instanceof TankCannonBlockEntity gun) || gun.caliber() != 125
                || VsPhysics.shipId(TankFeed.carrier(level, source)) != shipId) return null;
        Vec3 point = gun.getGuidanceBeamSource();
        if (point != null) {
            Vec3 origin = gun.pivotWorld();
            Vec3 axis = point.subtract(origin).normalize();
            double along = path.position.subtract(origin).dot(axis);
            // Ride the moving sight line rather than homing only on its far endpoint.
            return origin.add(axis.scale(Math.min(origin.distanceTo(point), Math.max(0, along) + 40)));
        }
        if (shipId == 0) return null;
        for (var spot : OpticalLaserSources.liveStations(level)) {
            if (operator.equals(spot.operator()) && spot.ownerShip() == shipId) return spot.point();
        }
        return null;
    }

    boolean tick(ServerLevel level) {
        Vec3 start = path.position;
        path.step(beam(level));
        Vec3 end = path.position;
        Vec3 dir = end.subtract(start).normalize();
        // Clip each section again after a confirmed breach. Vetoed contacts and exhausted energy stop the round.
        for (int n = 0; n < 16 && start.distanceToSqr(end) > 1e-9; ++n) {
            TankContact block = TankContact.first(level, start, end);
            Vec3 limit = block == null ? end : block.point();
            LivingEntity victim = null;
            Vec3 point = limit;
            boolean proximity = path.kind == TankAmmoKind.HEFRAG && path.limit < 2400 && path.distance > 12;
            double radius = proximity ? 1.7 : .07;
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(start, limit).inflate(radius))) {
                if (!possibleTarget(target)) continue;
                AABB bounds = target.getBoundingBox().inflate(radius);
                Vec3 hit = bounds.contains(start) ? start : bounds.clip(start, limit).orElse(null);
                if (hit == null || start.distanceToSqr(hit) >= start.distanceToSqr(point)) continue;
                victim = target;
                point = hit;
            }
            if (victim != null) {
                trace(level, point);
                impact(level, point, dir);
                if (!proximity) {
                    var damage = level.damageSources().thrown(null, level.getEntity(operator));
                    HitMarkerServer.directImpact(victim, damage, point);
                    victim.hurt(damage, (float) (90 * spec.damageScale()));
                }
                return false;
            }
            if (block == null) break;
            trace(level, limit);
            long target = VsPhysics.shipId(VsPhysics.shipAt(block.storage(), block.pos()));
            int domain = HitSfxService.vehicleDomain(level, target, HitSfxProbe.material(block.state()));
            if (block.turret() != null && domain == HitSfxRules.NONE) domain = HitSfxRules.GROUND;
            if (path.kind != TankAmmoKind.APFSDS) {
                boolean opened = path.kind != TankAmmoKind.HEFRAG && jet(level, block, dir);
                impact(level, limit, dir, domain, opened);
                return false;
            }
            double speed = path.velocity.length();
            TurretPenResult result = resolve(block, dir, speed, false, level.getRandom().nextDouble());
            if (result.outcome == TurretPen.BOUNCE) {
                Vec3 reflected = dir.subtract(block.normal().scale(2 * dir.dot(block.normal()))).normalize();
                TankEffects.emit(level, "bounce", spec.caliber(), path.kind, limit, reflected, domain, false);
                path.position = limit.add(block.normal().scale(.05));
                path.velocity = reflected.scale(speed * .65);
                path.distance -= limit.distanceTo(end);
                mass *= .67;
                return mass > .1 && speed > 2;
            }
            boolean opened = result.outcome == TurretPen.PENETRATE && block.pierce(mass * speed,shipId,operator);
            impact(level, limit, dir, domain, opened);
            if (!opened) return false;
            mass = result.mass;
            layers++;
            start = limit.add(dir.scale(.002));
            if (layers <= 4) spall(level, start, dir);
            if (result.shatter || mass < .1 || layers >= 12) return false;
            if (end.subtract(start).dot(dir) <= 0) break;
        }
        if (path.distance + 1e-6 >= path.limit || path.age > 400) {
            trace(level, end);
            if (path.kind == TankAmmoKind.HEFRAG && path.limit < 2400) impact(level, end, dir);
            return false;
        }
        if ((path.age & 1) == 0) trace(level, end);
        return true;
    }

    private boolean possibleTarget(LivingEntity entity) {
        return entity.isAlive() && !entity.isSpectator() && !operator.equals(entity.getUUID());
    }

    private void hurt(ServerLevel level, LivingEntity target, double damage) {
        target.hurt(level.damageSources().thrown(null, level.getEntity(operator)), (float) damage);
    }

    private TurretPenResult resolve(TankContact hit, Vec3 dir, double speed, boolean jet, double roll) {
        return penetration(mass, speed, Math.max(0, -dir.dot(hit.normal())), hit.resistance(jet), jet,
                hit.state().getBlock().defaultDestroyTime() < 0, roll);
    }

    static TurretPenResult penetration(double mass, double speed, double incidence, double resistance,
                                       boolean jet, boolean unbreakable, double roll) {
        return TurretPen.big(mass, speed, incidence, 0, 0, resistance, Math.sqrt(resistance),
                jet ? 9 : 8, 4, .3, .12, true, !jet, unbreakable, roll);
    }

    private boolean jet(ServerLevel level, TankContact hit, Vec3 direction) {
        boolean opened = false;
        // The jet's penetration energy is independent of the flight's residual velocity.
        Vec3 end = hit.point().add(direction.scale(path.kind == TankAmmoKind.ATGM ? 8 : 5));
        for (int i = 0; i < 7 && hit != null && mass > .1; i++) {
            TurretPenResult result = resolve(hit, direction, 14, true, 1);
            if (result.outcome != TurretPen.PENETRATE || !hit.pierce(mass * 14,shipId,operator)) break;
            opened = true;
            mass = result.mass;
            Vec3 start = hit.point().add(direction.scale(.004));
            if (end.subtract(start).dot(direction) <= 0) break;
            hit = TankContact.first(level, start, end);
            Vec3 limit = hit == null ? end : hit.point();
            for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(start, limit).inflate(.15))) {
                if (possibleTarget(victim) && victim.getBoundingBox().inflate(.15).clip(start, limit).isPresent())
                    hurt(level, victim, 68 * spec.damageScale());
            }
        }
        return opened;
    }

    private void spall(ServerLevel level, Vec3 start, Vec3 axis) {
        Vec3 side = axis.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < .001) side = axis.cross(new Vec3(1, 0, 0));
        side = side.normalize();
        Vec3 up = side.cross(axis);
        for (int i = 0; i < 9; i++) {
            double a = i * Math.PI / 4;
            Vec3 lateral = side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            Vec3 end = start.add(axis.scale(4)).add(lateral.scale(i == 8 ? 0 : 1.4));
            TankContact hit = TankContact.first(level, start, end);
            if (hit != null) {
                end = hit.point();
                if (ExistingBlockEntities.get(hit.storage(), hit.pos()) instanceof MagazineBlockEntity mag
                        && mag.zone() != null && mag.zone().hasExplosiveStock()) hit.pierce(10,shipId,operator);
            }
            for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(.15))) {
                if (possibleTarget(victim) && victim.getBoundingBox().inflate(.15).clip(start, end).isPresent())
                    hurt(level, victim, 24 * spec.damageScale());
            }
        }
    }

    private void impact(ServerLevel level, Vec3 point, Vec3 dir) {
        impact(level, point, dir, HitSfxRules.NONE, false);
    }

    private void impact(ServerLevel level, Vec3 point, Vec3 dir, int domain, boolean opened) {
        TankEffects.emit(level, "impact", spec.caliber(), path.kind, point, dir, domain, opened);
        if (!path.kind.explosionFlash()) return;
        double power = spec.damageScale() * switch (path.kind) {
            case HEFRAG -> 6;
            case ATGM -> 4;
            case HEATFS -> 3;
            default -> 0;
        };
        WeaponDestruction.withCustomFeedback(level, point, power,shipId,operator);
    }

    private void trace(ServerLevel level, Vec3 end) {
        if (end.distanceToSqr(lastTrace) < .01) return;
        TankEffects.emit(level, "trace", spec.caliber(), path.kind, lastTrace, end.subtract(lastTrace));
        lastTrace = end;
    }
}
