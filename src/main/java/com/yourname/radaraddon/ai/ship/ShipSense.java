package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.ai.tac.GaDriver;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What the ship AI may shoot at (SH-1), nearest first, by the hull's {@link ShipTargetPolicy} (the campaign's rule for its warships:
 * players who are not exempt and their VS vehicles within the stronghold's reach, never the campaign's own units; the owner's IFF rule for
 * a player-placed core, SH-3):
 * <ul>
 * <li>{@link #surface}: a VS hull whose centre is under SURFACE_AGL m above the sea / ground (a ship, a boat, a vehicle on the shore), or a
 * player on foot or swimming there (the gun only; anti-ship missiles need a hull);</li>
 * <li>{@link #air}: a player's VS hull higher than that (surface-to-air missiles).</li>
 * </ul>
 * Hulls under MIN_SPAN blocks across are not targets (debris). Top-level class.
 */
final class ShipSense {
	static final double SURFACE_AGL = 25, FOOT_AGL = 6, MIN_SPAN = 4, MIN_RANGE = 60;

	private ShipSense() {
	}

	static ShipTarget surface(ServerLevel l, long sid, Vec3 own, double reach, ShipTargetPolicy policy) {
		ShipTarget best = null;
		for (Object other : VS2ReflectionHelper.getAllShips(l)) {
			long oid = VS2ReflectionHelper.getShipId(other);
			if (oid == sid || oid <= 0L || !VS2ReflectionHelper.isShipInDimension(other, l) || !big(other)) continue;
			Vec3 op = VsPhysics.worldPos(other);
			if (op == null) continue;
			double d = op.distanceTo(own);
			if (d > reach || d < MIN_RANGE || (best != null && d >= best.dist)) continue;
			if (op.y - GaDriver.groundAt(l, op.x, op.z) > SURFACE_AGL || !policy.legalShip(l, sid, oid)) continue;
			best = new ShipTarget(oid, null, op, VsPhysics.pointVelocity(other, op), d);
		}
		for (ServerPlayer pl : l.players()) {
            if(com.yourname.radaraddon.campaign.FilmMode.hidden(pl))continue;
			Vec3 pp = pl.position();
			double d = pp.distanceTo(own);
			if (d > reach || d < MIN_RANGE || pl.getVehicle() != null || (best != null && d >= best.dist)) continue;
			if (pp.y - GaDriver.groundAt(l, pp.x, pp.z) > FOOT_AGL && !pl.isInWater()) continue;
			if (!policy.legalPlayer(l, sid, pl)) continue;
			best = new ShipTarget(0L, pl.getUUID(), pp, pl.getDeltaMovement().scale(20.0), d);
		}
		return best;
	}

	static ShipTarget air(ServerLevel l, long sid, Vec3 own, double reach, ShipTargetPolicy policy) {
		ShipTarget best = null;
		for (Object other : VS2ReflectionHelper.getAllShips(l)) {
			long oid = VS2ReflectionHelper.getShipId(other);
			if (oid == sid || oid <= 0L || !VS2ReflectionHelper.isShipInDimension(other, l) || !big(other)) continue;
			Vec3 op = VsPhysics.worldPos(other);
			if (op == null) continue;
			double d = op.distanceTo(own);
			if (d > reach || d < MIN_RANGE || (best != null && d >= best.dist)) continue;
			if (op.y - GaDriver.groundAt(l, op.x, op.z) <= SURFACE_AGL || !policy.legalShip(l, sid, oid)) continue;
			best = new ShipTarget(oid, null, op, VsPhysics.pointVelocity(other, op), d);
		}
		return best;
	}

	/** One named hull as a target (SH-3: the attacker first), if loaded, on the surface, big enough, within reach and legal; else null. */
	static ShipTarget hull(ServerLevel l, long sid, long oid, Vec3 own, double reach, ShipTargetPolicy policy) {
		if (oid <= 0 || oid == sid) return null;
		Object other = VsPhysics.shipById(l, oid);
		if (other == null || !VS2ReflectionHelper.isShipInDimension(other, l) || !big(other)) return null;
		Vec3 op = VsPhysics.worldPos(other);
		if (op == null) return null;
		double d = op.distanceTo(own);
		if (d > reach || d < MIN_RANGE || op.y - GaDriver.groundAt(l, op.x, op.z) > SURFACE_AGL || !policy.legalShip(l, sid, oid)) return null;
		return new ShipTarget(oid, null, op, VsPhysics.pointVelocity(other, op), d);
	}

	/** The target where it is now; null when it is gone or no longer legal. */
	static ShipTarget now(ServerLevel l, long sid, ShipTarget t, Vec3 own, ShipTargetPolicy policy) {
		if (t == null || own == null) return null;
		if (t.shipId > 0) {
			Object s = VsPhysics.shipById(l, t.shipId);
			Vec3 p = s == null ? null : VsPhysics.worldPos(s);
			if (p == null || !policy.legalShip(l, sid, t.shipId)) return null;
			return new ShipTarget(t.shipId, null, p, VsPhysics.pointVelocity(s, p), p.distanceTo(own));
		}
		ServerPlayer pl = t.player == null ? null : (ServerPlayer) l.getPlayerByUUID(t.player);
		if (pl == null || !pl.isAlive() || pl.isSpectator() || com.yourname.radaraddon.campaign.FilmMode.hidden(pl) || !policy.legalPlayer(l, sid, pl)) return null;
		return new ShipTarget(0L, t.player, pl.position(), pl.getDeltaMovement().scale(20.0), pl.position().distanceTo(own));
	}

	private static boolean big(Object ship) {
		AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
		return box != null && Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) >= MIN_SPAN;
	}
}
