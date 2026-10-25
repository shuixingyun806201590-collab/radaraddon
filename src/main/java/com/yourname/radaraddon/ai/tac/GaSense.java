package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.ai.AiMissileTargeting;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Ground / sea targets of the ground-attack AI (GA-1), nearest first, within SCAN m: VS hulls whose centre is under GROUND_AGL m above
 * the ground or the sea (the same legality as the old AI's missiles: AiMissileTargeting.stillLegalBvr - IFF, team, pool, jamming) and
 * players on foot or swimming there (stillLegalBvrPlayer: creative players count, user 10-25 "包括创造模式"; spectators, fake players and
 * friends do not). A player riding something is left to the hull. Top-level class.
 */
final class GaSense {
	static final double SCAN = 5000, GROUND_AGL = 25, FOOT_AGL = 6, MIN_SPAN = 4, MIN_RANGE = 50;

	private GaSense() {
	}

	static List<GaTarget> scan(ServerLevel l, Object ship, long sid, Vec3 own) {
		List<GaTarget> out = new ArrayList<>();
		BlockPos brain = TacSense.brainPos(ship);
		if (brain == null || own == null) return out;
		for (Object other : VS2ReflectionHelper.getAllShips(l)) {
			long oid = VS2ReflectionHelper.getShipId(other);
			if (oid == sid || oid <= 0L || !VS2ReflectionHelper.isShipInDimension(other, l)) continue;
			AABB box = VS2ReflectionHelper.getShipyardAABB(other);
			if (box == null || Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) < MIN_SPAN) continue;
			Vec3 op = VsPhysics.worldPos(other);
			if (op == null) continue;
			double d = op.distanceTo(own);
			if (d > SCAN || op.y - TacSense.ground(l, op.x, op.z) > GROUND_AGL) continue;
			if (!AiMissileTargeting.stillLegalBvr(l, brain, sid, oid, MIN_RANGE, SCAN)) continue;
			out.add(new GaTarget(oid, null, op, VsPhysics.pointVelocity(other, op), d));
		}
		for (ServerPlayer pl : l.players()) {
			Vec3 pp = pl.position();
			double d = pp.distanceTo(own);
			if (d > SCAN || pl.getVehicle() != null) continue;
			if (pp.y - TacSense.ground(l, pp.x, pp.z) > FOOT_AGL && !pl.isInWater()) continue;
			if (!AiMissileTargeting.stillLegalBvrPlayer(l, brain, sid, pl, MIN_RANGE, SCAN)) continue;
			out.add(new GaTarget(0L, pl.getUUID(), pp, pl.getDeltaMovement().scale(20.0), d));
		}
		out.sort(Comparator.comparingDouble(g -> g.dist));
		return out;
	}

	/** The target where it is now (positions in the scan are up to GaPilot.SCAN_EVERY ticks old); null when gone. */
	static GaTarget now(ServerLevel l, GaTarget g, Vec3 own) {
		if (g == null || own == null) return null;
		if (g.shipId > 0) {
			Object s = VsPhysics.shipById(l, g.shipId);
			Vec3 p = s == null ? null : VsPhysics.worldPos(s);
			return p == null ? null : new GaTarget(g.shipId, null, p, VsPhysics.pointVelocity(s, p), p.distanceTo(own));
		}
		ServerPlayer pl = g.player == null ? null : (ServerPlayer) l.getPlayerByUUID(g.player);
		if (pl == null || !pl.isAlive() || pl.isSpectator()) return null;
		return new GaTarget(0L, g.player, pl.position(), pl.getDeltaMovement().scale(20.0), pl.position().distanceTo(own));
	}
}
