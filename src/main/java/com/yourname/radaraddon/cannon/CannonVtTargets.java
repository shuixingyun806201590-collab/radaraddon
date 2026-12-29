package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.ai.ground.ifv.GroundIff;
import com.yourname.radaraddon.ai.ground.ifv.GroundRelation;
import com.yourname.radaraddon.campaign.soldier.SoldierBody;
import com.yourname.radaraddon.campaign.soldier.SoldierSide;
import com.yourname.radaraddon.cannon.seat.SeatCannonControl;
import com.yourname.radaraddon.combat.TargetIff;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Launch identity survives a dismount. Resolve target allegiance and deck contact at query time. */
final class CannonVtTargets {
    private final Vec3 muzzle;
    private final UUID operator;
    private final TargetIff source;
    private final double radius;

    CannonVtTargets(ServerLevel level, long ship, Vec3 muzzle, double radius) {
        this.muzzle = muzzle;
        this.radius = radius;
        operator = ship == 0 ? null : SeatCannonControl.firingPilot(level, ship);
        source = TargetIff.at(level, ship, muzzle);
    }

    private static long hull(Entity entity) {
        Object seat = entity.isPassenger() ? VsPhysics.seatedShip(entity) : null;
        return VsPhysics.shipId(seat != null ? seat : VsPhysics.entityShip(entity));
    }

    boolean protectedTarget(Entity entity) {
        return CannonVtFuse.protectedTarget(operator, entity.getUUID(), source.hull(),
                source.hull() == 0 ? 0 : hull(entity));
    }

    private boolean hostile(ServerLevel level, Entity entity) {
        long other = hull(entity);
        if (CannonVtFuse.protectedTarget(operator, entity.getUUID(), source.hull(), other)
                || source.friendly(level, other)) return false;
        if (operator != null && level.getEntity(operator) instanceof ServerPlayer pilot && pilot.isAlliedTo(entity))
            return false;
        if (entity instanceof ServerPlayer player && (player.isCreative()
                || (source.hull() != 0 && TaovAllyIff.isFriendlyPlayer(level, source.hull(), player)))) return false;
        if (source.hull() != 0) {
            GroundRelation relation = other != 0 ? GroundIff.ship(level, source.hull(), operator, other)
                    : entity instanceof LivingEntity living ? GroundIff.entity(level, source.hull(), operator, living)
                    : GroundRelation.NEUTRAL;
            if (relation != GroundRelation.NEUTRAL) return relation == GroundRelation.HOSTILE;
        }
        if (entity instanceof SoldierBody soldier) return soldier.side() == SoldierSide.ENEMY;
        return entity instanceof Enemy;
    }

    /** Return the earliest visible trigger along this tick, never beyond a direct hit. */
    Vec3 first(ServerLevel level, AutocannonShellEntity round, Vec3 start, Vec3 stop) {
        double armed = CannonVtFuse.armedFrom(muzzle, start, stop, round.tickCount, round.armingDistance());
        if (armed == CannonVtFuse.MISS || radius <= 0) return null;
        double nearest = CannonVtFuse.MISS;
        Vec3 point = null;
        var search = new AABB(start, stop).inflate(radius + 1e-6);
        for (var e : level.getEntities(round, search, e -> e.isAlive() && !e.isSpectator()
                && (e instanceof LivingEntity || e.isVehicle() || e instanceof Enemy))) {
            if (!CannonVtFuse.armed(muzzle, e.position())) continue;
            AABB box = e.getBoundingBox();
            double t = CannonVtFuse.entry(start, stop, armed, box, radius);
            if (t >= nearest || !hostile(level, e)) continue;
            Vec3 at = start.lerp(stop, t);
            Vec3 center = box.getCenter();
            if (!WorldShipRayClip.loadedColumns(level, at, center)
                    || !WorldShipRayClip.clip(level, at, center, source.hull()).miss()) continue;
            nearest = t;
            point = at;
        }
        return point;
    }
}
