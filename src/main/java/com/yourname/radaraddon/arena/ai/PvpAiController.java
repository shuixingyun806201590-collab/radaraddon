package com.yourname.radaraddon.arena.ai;

import com.yourname.radaraddon.arena.ArenaAiTargeting;
import com.yourname.radaraddon.arena.ArenaSide;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.facade.VsFacade;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Per-ship chase controller for native PVP AI.
 */
public final class PvpAiController {

    public enum Kind { SURFACE, AIR }

    public final long shipId;
    public final ArenaSide side;
    public final Kind kind;
    public final UUID botPlayerId;
    public boolean frozen;

    private Object applier;

    public PvpAiController(long shipId, ArenaSide side, Kind kind, UUID botPlayerId) {
        this.shipId = shipId;
        this.side = side;
        this.kind = kind;
        this.botPlayerId = botPlayerId;
    }

    public void tick(ServerLevel level) {
        if (frozen || shipId <= 0) return;
        Object ship = VS2ReflectionHelper.getShipById(level, shipId);
        if (ship == null) return;
        VsPhysics.wake(ship);
        if (applier == null) applier = VsFacade.attachApplier(ship);

        Vec3 self = VsPhysics.worldPos(ship);
        if (self == null) return;

        Vec3 target = pickTarget(level, ship, self);
        if (target == null) {
            damp(ship);
            return;
        }

        Vec3 to = target.subtract(self);
        double dist = to.length();
        if (dist < 1e-3) return;
        Vec3 dir = to.scale(1.0 / dist);

        double mass = Math.max(1000.0, VsPhysics.mass(ship));
        double thrust = (kind == Kind.AIR ? 220_000.0 : 160_000.0) * (mass / 100000.0);

        double desired = kind == Kind.AIR ? 35.0 : 45.0;
        double approach = dist > desired ? 1.0 : (dist < desired * 0.6 ? -0.35 : 0.15);
        Vec3 force = dir.scale(thrust * approach);

        if (kind == Kind.AIR) {
            double targetY = target.y + 12.0;
            double dy = targetY - self.y;
            force = force.add(0, Math.max(-1, Math.min(1, dy / 20.0)) * thrust * 0.55, 0);
        } else {
            if (self.y < 62) force = force.add(0, thrust * 0.25, 0);
            if (self.y > 72) force = force.add(0, -thrust * 0.2, 0);
        }

        VsFacade.applyForce(ship, applier, force);

        Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
        Vec3 flat = new Vec3(dir.x, 0, dir.z);
        Vec3 fwd = VS2ReflectionHelper.getShipForward(ship);
        if (flat.lengthSqr() > 1e-6 && fwd != null) {
            // 机头→目标的航向误差（绕世界 +Y）+ 偏航角速度阻尼；惯量按 5×7 船体近似 m·6
            flat = flat.normalize();
            double err = Math.atan2(fwd.z * flat.x - fwd.x * flat.z, fwd.x * flat.x + fwd.z * flat.z);
            double yawRate = VS2ReflectionHelper.getShipOmega(ship).y;
            double inertia = mass * 6.0;
            VsFacade.applyTorque(ship, new Vec3(0, inertia * (0.6 * err - 1.6 * yawRate), 0));
        }
        if (vel != null && vel.lengthSqr() > 4) {
            VsFacade.applyForce(ship, applier, vel.scale(-mass * 0.4));
        }
    }

    private Vec3 pickTarget(ServerLevel level, Object ship, Vec3 self) {
        Object enemyShip = ArenaAiTargeting.nearestEnemyShip(level, shipId, ship, self);
        if (enemyShip != null) {
            Vec3 p = VsPhysics.worldPos(enemyShip);
            if (p != null) return p;
        }
        ServerPlayer pl = ArenaAiTargeting.nearestEnemyPlayer(level, shipId, ship, self);
        return pl != null ? pl.position() : null;
    }

    private void damp(Object ship) {
        Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
        if (vel == null || vel.lengthSqr() < 0.01) return;
        double mass = Math.max(1000.0, VsPhysics.mass(ship));
        VsFacade.applyForce(ship, applier, vel.scale(-mass * 1.5));
    }
}
