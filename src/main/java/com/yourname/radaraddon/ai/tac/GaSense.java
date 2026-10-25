package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.ai.AiMissileTargeting;
import com.yourname.radaraddon.campaign.CampaignAiPilots;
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
 * friends do not). A player riding something is left to the hull. A campaign hull (CZ-1, CampaignAiPilots) takes the campaign's rule
 * instead of the IFF one: only players who are not exempt, and their VS vehicles, near its stronghold; never the campaign's own units.
 * Top-level class.
 */
final class GaSense {
	static final double SCAN = 5000, GROUND_AGL = 25, FOOT_AGL = 6, MIN_SPAN = 4, MIN_RANGE = 50;

	private GaSense() {
	}

	static List<GaTarget> scan(ServerLevel l, Object ship, long sid, Vec3 own) {
		List<GaTarget> out = new ArrayList<>();
		BlockPos brain = TacSense.brainPos(ship);
		if (brain == null || own == null) return out;
		boolean campaign = CampaignAiPilots.flies(sid);
		for (Object other : VS2ReflectionHelper.getAllShips(l)) {
			long oid = VS2ReflectionHelper.getShipId(other);
			if (oid == sid || oid <= 0L || !VS2ReflectionHelper.isShipInDimension(other, l)) continue;
			AABB box = VS2ReflectionHelper.getShipyardAABB(other);
			if (box == null || Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) < MIN_SPAN) continue;
			Vec3 op = VsPhysics.worldPos(other);
			if (op == null) continue;
			double d = op.distanceTo(own);
			if (d > SCAN || op.y - TacSense.ground(l, op.x, op.z) > GROUND_AGL) continue;
			if (campaign ? d < MIN_RANGE || !CampaignAiPilots.legalShip(l, sid, oid) : !AiMissileTargeting.stillLegalBvr(l, brain, sid, oid, MIN_RANGE, SCAN)) continue;
			out.add(new GaTarget(oid, null, op, VsPhysics.pointVelocity(other, op), d));
		}
		for (ServerPlayer pl : l.players()) {
			Vec3 pp = pl.position();
			double d = pp.distanceTo(own);
			if (d > SCAN || pl.getVehicle() != null) continue;
			if (pp.y - TacSense.ground(l, pp.x, pp.z) > FOOT_AGL && !pl.isInWater()) continue;
			if (campaign ? d < MIN_RANGE || !CampaignAiPilots.legalPlayer(l, sid, pl) : !AiMissileTargeting.stillLegalBvrPlayer(l, brain, sid, pl, MIN_RANGE, SCAN)) continue;
			out.add(new GaTarget(0L, pl.getUUID(), pp, pl.getDeltaMovement().scale(20.0), d));
		}
		out.sort(Comparator.comparingDouble(g -> g.dist));
		return out;
	}

	static final double CORRIDOR = 300, CORRIDOR_STEP = 20, CORRIDOR_RISE = 40, LOS_STEP = 10, LOS_SHORT = 15, BREAK_LOOK = 300;

	/** Least clearance over the ground along the next GaPlanner.DIVE_LOOK s of flight, every 0.5 s (TacSense.ground: loaded heights). */
	static double aglNear(ServerLevel l, TacV pos, TacV vel) {
		double least = pos.y - TacSense.ground(l, pos.x, pos.z);
		for (double s = 0.5; s <= GaPlanner.DIVE_LOOK + 1e-9; s += 0.5) {
			TacV at = pos.add(vel.scale(s));
			least = Math.min(least, at.y - TacSense.ground(l, at.x, at.z));
		}
		return least;
	}

	/**
	 * Terrain or a building in front (user 10-25 "前面有没有地形或者建筑遮挡"), from loaded MOTION_BLOCKING heights only (TacSense.ground):
	 * the line from us to the target dips under the ground short of the target, or the fly-over corridor beyond the target along
	 * heading (atan2(x, z)) rises more than CORRIDOR_RISE m above the target's ground within CORRIDOR m.
	 */
	static boolean blocked(ServerLevel l, Vec3 own, Vec3 tgt, double heading) {
		if (!clear(l, own, tgt)) return true;
		double base = TacSense.ground(l, tgt.x, tgt.z), sx = Math.sin(heading), sz = Math.cos(heading);
		for (double s = CORRIDOR_STEP; s <= CORRIDOR; s += CORRIDOR_STEP) {
			if (TacSense.ground(l, tgt.x + sx * s, tgt.z + sz * s) > base + CORRIDOR_RISE) return true;
		}
		return false;
	}

	/** The line from own to tgt stays over the loaded ground (MOTION_BLOCKING heights, every LOS_STEP m, the last LOS_SHORT m not checked). */
	static boolean clear(ServerLevel l, Vec3 own, Vec3 tgt) {
		double dx = tgt.x - own.x, dz = tgt.z - own.z, h = Math.hypot(dx, dz);
		int steps = Math.max(4, (int) (h / LOS_STEP));
		for (int i = 1; i < steps; i++) {
			double t = i / (double) steps;
			if (h * (1 - t) < LOS_SHORT) break;
			double x = own.x + dx * t, z = own.z + dz * t, y = own.y + (tgt.y - own.y) * t;
			if (TacSense.ground(l, x, z) > y) return false;
		}
		return true;
	}

	/** Side to break to off a blocked pass: +1 = heading + SIDE_BREAK, -1 = heading - SIDE_BREAK, whichever has the lower highest point. */
	static int breakSide(ServerLevel l, Vec3 at, double heading) {
		double[] high = new double[2];
		for (int k = 0; k < 2; k++) {
			double hd = heading + (k == 0 ? 1 : -1) * GaPlanner.SIDE_BREAK, sx = Math.sin(hd), sz = Math.cos(hd);
			high[k] = -1e9;
			for (double s = CORRIDOR_STEP; s <= BREAK_LOOK; s += CORRIDOR_STEP) high[k] = Math.max(high[k], TacSense.ground(l, at.x + sx * s, at.z + sz * s));
		}
		return high[1] < high[0] ? -1 : 1;
	}

	/** The target where it is now (positions in the scan are up to GaPilot.SCAN_EVERY ticks old); null when gone. */
	static GaTarget now(ServerLevel l, GaTarget g, Vec3 own) {
		if (g == null || own == null) return null;
		if (g.point) return GaTarget.point(g.pos, g.pos.distanceTo(own));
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
