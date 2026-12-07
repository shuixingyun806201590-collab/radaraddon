package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.vs2.KinematicShipVelocity;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Static shell for live campaign aircraft (user 10-22, prototype behind config "shell", default off).
 *
 * Between shell_near (1500) and shell_far (3500) of every player the unit is a real TAOV hull (ship id, team, radar
 * picture, racks) but static: no dynamics, no follow-the-aircraft world-chunk tickets (AiFarKeep / representation
 * lease). The campaign flies it with the same mover as the virtual layer and teleports the hull to that pose (full
 * rotation) every shell_period ticks; the computed velocity is published through KinematicShipVelocity so launch
 * inertia, radar Doppler and missile lead see the real flight. Inside shell_near it is handed to physics and TAOV with
 * that velocity (one physics slot, live_limit); with none free it waits on the shell_near circle. No battle-damage flight
 * model: hits count through the campaign's damage / reward path as before. Top-level class (tick path).
 */
public final class CampaignShell {
    private CampaignShell() {}

    static boolean on(CampaignSavedData d) { return d.config.get("shell") >= 1; }

    /**
     * Hull attitude vs flight attitude, per blueprint: hull = attitude * nose. The campaign's attitude convention is the
     * mover's (rotationYXZ of the velocity: +Z forward); a TAOV blueprint may be built along another axis. Learned from
     * fixed-wing physics flight above NOSE_SPEED (nose-first); identity until then. Memory only.
     */
    private static final java.util.Map<String, org.joml.Quaterniond> NOSE = new java.util.concurrent.ConcurrentHashMap<>();
    static final double NOSE_SPEED = 40;

    static org.joml.Quaterniond heading(Vec3 v) {
        return new org.joml.Quaterniond().rotationYXZ(Math.atan2(-v.x, v.z), Math.atan2(v.y, Math.hypot(v.x, v.z)), 0);
    }

    /** Pose to teleport / spawn the hull at. */
    static org.joml.Quaterniond hull(CampaignUnit u) {
        org.joml.Quaterniond q = new org.joml.Quaterniond(u.rotation);
        org.joml.Quaterniond nose = NOSE.get(u.blueprint);
        if (nose != null) q.mul(nose);
        return finite(q);
    }

    /** Flight attitude from the hull's real rotation. */
    static org.joml.Quaterniond attitude(CampaignUnit u, org.joml.Quaterniondc hullRot) {
        org.joml.Quaterniond q = new org.joml.Quaterniond(hullRot);
        org.joml.Quaterniond nose = NOSE.get(u.blueprint);
        if (nose != null) q.mul(new org.joml.Quaterniond(nose).conjugate());
        return finite(q);
    }

    /** Fixed-wing physics flight: average the hull-vs-heading offset of this blueprint. */
    static void learnNose(CampaignUnit u, org.joml.Quaterniondc hullRot) {
        if (u.shell || !(u.kind == CampaignKind.FIGHTER || u.kind == CampaignKind.BOMBER) || u.vel.lengthSqr() < NOSE_SPEED * NOSE_SPEED) return;
        org.joml.Quaterniond offset = heading(u.vel).conjugate().mul(hullRot);
        if (!Double.isFinite(offset.lengthSquared()) || offset.lengthSquared() < 1e-9) return;
        offset.normalize();
        NOSE.merge(u.blueprint, offset, (old, now) -> old.slerp(now, .02).normalize());
    }

    private static org.joml.Quaterniond finite(org.joml.Quaterniond q) {
        if (!Double.isFinite(q.lengthSquared()) || q.lengthSquared() < 1e-9) return q.identity();
        return q.normalize();
    }

    static boolean kind(CampaignKind k) { return k == CampaignKind.FIGHTER || k == CampaignKind.BOMBER || k == CampaignKind.HELI; }

    /** How far out a unit of this kind becomes real: shell_far for shell kinds when on, else materialize. */
    static double spawnRange(CampaignSavedData d, CampaignKind k) {
        double materialize = d.config.get("materialize");
        return on(d) && kind(k) ? Math.max(materialize, d.config.get("shell_far")) : materialize;
    }

    /** Back to virtual past this (kept clear of the shell band so a shell is not torn down at its outer edge). */
    static double dropRange(CampaignSavedData d, CampaignKind k) {
        double virtualize = d.config.get("virtualize");
        return on(d) && kind(k) ? Math.max(virtualize, d.config.get("shell_far") + 600) : virtualize;
    }

    /** A committed encounter keeps physical representation throughout the 20km arena. */
    static double spawnRange(CampaignSavedData d, CampaignUnit u) {
        return CampaignEncounter.spawnRange(spawnRange(d,u.kind), CampaignEncounter.participating(u));
    }

    static double dropRange(CampaignSavedData d, CampaignUnit u) {
        return CampaignEncounter.dropRange(dropRange(d,u.kind), CampaignEncounter.participating(u));
    }

    static int shells(CampaignSavedData d) {
        int n = 0;
        for (CampaignUnit u : d.units.values()) if (u.alive() && u.live() && u.shell) n++;
        return n;
    }

    /** Units that cost physics: real, not virtual, not a shell. */
    static int physics(CampaignSavedData d) {
        int n = 0;
        for (CampaignUnit u : d.units.values()) if (u.alive() && u.kind.mobile() && !u.representation.equals("VIRTUAL") && !u.shell) n++;
        return n;
    }

    static boolean room(CampaignSavedData d) { return on(d) && shells(d) < (int) d.config.get("shell_limit"); }

    /** A freshly bound or a cooled-down physics unit that should fly as a shell. */
    static boolean wants(ServerLevel l, CampaignSavedData d, CampaignUnit u) {
        return !CampaignEncounter.participating(u) && !CampaignWeaponRetention.holds(l,u) && !u.shell && kind(u.kind) && room(d) && CampaignRuntime.near(l, u.pos) > d.config.get("shell_near");
    }

    public static boolean isShell(ServerLevel l, long shipId) {
        CampaignUnit u = CampaignRuntime.unit(l, shipId);
        return u != null && u.shell && u.shipId == shipId;
    }

    static boolean enter(ServerLevel l, CampaignSavedData d, CampaignUnit u, Object ship) {
        if (ship == null || CampaignEncounter.participating(u) || CampaignWeaponRetention.holdsNow(l,u)) return false;
        VsPhysics.setStatic(ship, true); // a hold: QoS / control wake never clear it
        u.shell = true;
        com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.release(l, u.id);
        com.yourname.radaraddon.ai.AiFarKeep.release(l, u.shipId);
        KinematicShipVelocity.put(u.shipId, u.vel);
        VS2ShipOps.teleportKinematic(l, ship, u.pos, hull(u), u.vel);
        d.setDirty();
        return true;
    }

    /** Hand the hull to physics / TAOV, flying at the computed velocity. */
    static void release(ServerLevel l, CampaignSavedData d, CampaignUnit u, Object ship) {
        u.shell = false;
        LOCK_SINCE.remove(u.id);
        KinematicShipVelocity.remove(u.shipId);
        if (ship != null) {
            VsPhysics.setStatic(ship, false);
            VS2ShipOps.teleportKinematic(l, ship, u.pos, hull(u), u.vel);
        }
        u.farSince = -1;
        d.setDirty();
    }

    /** Per tick for a live shell, in place of CampaignBodies.update. */
    static void tick(ServerLevel l, CampaignSavedData d, CampaignUnit u) {
        Object ship = VsPhysics.shipById(l, u.shipId);
        if (ship == null) { KinematicShipVelocity.remove(u.shipId); return; } // schedule() reconciles a vanished hull
        if (VsPhysics.knownElsewhere(l, ship)) return; // DIM-1: a hull in another dimension is not flown; schedule() lets it go (CampaignBodies.exiles)
        double near = d.config.get("shell_near");
        boolean slot = CampaignShell.physics(d) < d.config.get("live_limit");
        if (CampaignEncounter.participating(u) || CampaignWeaponRetention.holds(l,u)) {
            // Existing shells from older saves queue for a real slot; never fire or pose a combat stand-in.
            if (slot) release(l,d,u,ship);
            else u.diagnostic="waiting_encounter_physics";
            return;
        }
        if (!on(d) || CampaignRuntime.near(l, u.pos) <= near && slot) { release(l, d, u, ship); return; }
        if (!VsPhysics.isStaticHeld(u.shipId)) VsPhysics.setStatic(ship, true); // after a restart the hold set is empty
        long id = u.shipId;
        CampaignRuntime.move(l, d, u);
        if (!u.alive()) { teardown(l, d, u, id); return; } // flew home and retired
        if (!slot) holdOutside(l, u, near + 100);
        long period = Math.max(1, Math.round(d.config.get("shell_period")));
        if (Math.floorMod(d.clock + u.contact, period) == 0) VS2ShipOps.teleportKinematic(l, ship, u.pos, hull(u), u.vel);
        KinematicShipVelocity.put(id, u.vel);
        if (ship instanceof org.valkyrienskies.core.api.ships.ServerShip vs && d.clock % 20 == 0) CampaignBodies.keepInfo(vs, u);
        if (d.clock % 40 == 0) CampaignBodies.scanLoadout(l, u);
        if (u.fuel <= 60 || !u.armed() && !u.task.equals("EGRESS")) u.task = "RETURN";
        fire(l, d, u);
    }

    /** Round a shell fires beyond visual range (FOX3 fighters only; FOX2 waits until it is a physics aircraft). */
    static final com.yourname.radaraddon.fleet.FleetRound AAM = com.yourname.radaraddon.fleet.FleetRound.R37M;
    /** Between one shell's launches (ticks); the lock must have shown on the target's RWR for LOCK_LEAD first. */
    static final long FIRE_GAP = 200, LOCK_LEAD = CampaignBases.LOCK_LEAD;
    /** R-37M carried per aircraft (user 10-22: "只有两颗 且不会同时发射"); one in flight at a time. */
    static final int AAM_ROUNDS = 2;
    private static final java.util.Map<java.util.UUID, Long> LOCK_SINCE = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Logical BVR shot from a shell (user 10-22: "逻辑导弹吧 不依赖taov"): the campaign's own missile layer
     * (CampaignCombat.adopt), not TAOV racks. Midcourse on this aircraft's track, then the round's own seeker
     * (CampaignCombat.step). Launch velocity is the shell's computed flight plus a small eject: nothing to inherit from.
     */
    static void fire(ServerLevel l, CampaignSavedData d, CampaignUnit u) {
        if (u.kind != CampaignKind.FIGHTER || !u.blueprint.contains("FOX3") || u.ammo <= 0 || u.bvr >= AAM_ROUNDS || u.hostile == null) { LOCK_SINCE.remove(u.id); return; }
        ServerPlayer foe = l.getServer().getPlayerList().getPlayer(u.hostile);
        long target = foe == null || foe.serverLevel() != l ? 0 : CampaignIntel.playerShip(foe);
        if (target == 0 || !CampaignBodies.permits(l, u.shipId, target)) { LOCK_SINCE.remove(u.id); return; }
        Object hull = VsPhysics.shipById(l, target);
        Vec3 aim = hull == null ? null : VsPhysics.worldPos(hull);
        double far = d.config.get("shell_far");
        if (aim == null || aim.distanceToSqr(u.pos) > far * far) { LOCK_SINCE.remove(u.id); return; }
        // Lock first: the target's RWR shows this track illumination (HUD LCK) for LOCK_LEAD before a launch.
        if (d.clock % 10 == 0) {
            Vec3 to = aim.subtract(u.pos);
            com.yourname.radaraddon.radar.SensorIlluminateIndex.publish(l, target, u.contact,
                    com.yourname.radaraddon.sensor.IlluminateKind.TRACK, Math.toDegrees(Math.atan2(to.z, to.x)), 1f);
            for (ServerPlayer crew : l.players()) if (CampaignIntel.playerShip(crew) == target) CampaignThreats.locked(crew, l.getGameTime());
        }
        long since = LOCK_SINCE.computeIfAbsent(u.id, k -> d.clock);
        if (d.clock - since < LOCK_LEAD || d.clock < u.restartAfter) return;
        if (CampaignCombat.shots(l).stream().anyMatch(s -> s.source == u.contact && !s.ended)) return; // shoot-look-shoot
        net.minecraft.world.entity.projectile.Projectile arrow = com.yourname.radaraddon.fleet.FleetLaunch.create(l, AAM);
        if (arrow == null) return;
        Vec3 fwd = u.vel.lengthSqr() > 1 ? u.vel.normalize() : aim.subtract(u.pos).normalize();
        arrow.setPos(u.pos.add(fwd.scale(u.kind.dz * .5 + AAM.halfLength() + 1)).add(0, -2, 0));
        arrow.setDeltaMovement(u.vel.scale(1 / 20.0).add(fwd.scale(.3))); // carrier flight (blocks/tick) + eject
        com.yourname.radaraddon.fleet.FleetFlight.initialize(arrow, fwd);
        arrow.getPersistentData().putDouble("fadongji", com.yourname.radaraddon.BombDropSafe.CRUISE_MOTOR_TICKS);
        arrow.getPersistentData().putLong("CampaignSource", u.contact);
        arrow.getPersistentData().putLong("target_ship", target);
        if (!CampaignCombat.adopt(l, arrow)) { u.restartAfter = d.clock + 40; return; }
        CampaignCombat.seedTrack(l, arrow.getUUID(), aim, d.clock);
        u.ammo = Math.max(0, u.ammo - 1);
        u.bvr++;
        u.restartAfter = d.clock + FIRE_GAP;
        d.setDirty();
    }

    /** No physics slot free: stay on the circle just outside shell_near of the nearest player (out of sight anyway). */
    private static void holdOutside(ServerLevel l, CampaignUnit u, double radius) {
        Vec3 pp = null; double best = Double.POSITIVE_INFINITY;
        for (ServerPlayer p : l.players()) {
            if (p.isSpectator()) continue;
            Vec3 at = CampaignIntel.playerPos(p);
            double dd = at.distanceToSqr(u.pos);
            if (dd < best) { best = dd; pp = at; }
        }
        if (pp == null || best >= radius * radius) return;
        Vec3 off = new Vec3(u.pos.x - pp.x, 0, u.pos.z - pp.z);
        double h = off.length();
        if (h < 1) off = new Vec3(1, 0, 0); else off = off.scale(1 / h);
        double dy = u.pos.y - pp.y, flat = Math.sqrt(Math.max(0, radius * radius - dy * dy));
        u.pos = new Vec3(pp.x + off.x * flat, u.pos.y, pp.z + off.z * flat);
    }

    /** A retired shell (reached home) leaves no orphan hull behind. */
    private static void teardown(ServerLevel l, CampaignSavedData d, CampaignUnit u, long id) {
        KinematicShipVelocity.remove(id);
        CampaignBodies.TEARDOWN.add(id);
        try {
            com.yourname.radaraddon.munitions.AiCombatMass.discardAi(l, id);
            com.yourname.radaraddon.vs2.VS2ShipOps.deleteShipById(l, id);
        } finally {
            CampaignBodies.TEARDOWN.remove(id);
        }
        u.shell = false;
        if (VsPhysics.shipById(l, id) == null) { u.shipId = 0; d.shipsChanged(); }
        d.setDirty();
    }
}
