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
        return !u.shell && kind(u.kind) && room(d) && CampaignRuntime.near(l, u.pos) > d.config.get("shell_near");
    }

    public static boolean isShell(ServerLevel l, long shipId) {
        CampaignUnit u = CampaignRuntime.unit(l, shipId);
        return u != null && u.shell && u.shipId == shipId;
    }

    static void enter(ServerLevel l, CampaignSavedData d, CampaignUnit u, Object ship) {
        if (ship == null) return;
        VsPhysics.setStatic(ship, true); // a hold: QoS / control wake never clear it
        u.shell = true;
        com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.release(l, u.id);
        com.yourname.radaraddon.ai.AiFarKeep.release(l, u.shipId);
        KinematicShipVelocity.put(u.shipId, u.vel);
        VS2ShipOps.teleportKinematic(l, ship, u.pos, hull(u), u.vel);
        d.setDirty();
    }

    /** Hand the hull to physics / TAOV, flying at the computed velocity. */
    static void release(ServerLevel l, CampaignSavedData d, CampaignUnit u, Object ship) {
        u.shell = false;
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
        double near = d.config.get("shell_near");
        boolean slot = CampaignShell.physics(d) < d.config.get("live_limit");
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
        if (u.fuel <= 60 || !u.armed()) u.task = "RETURN";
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
