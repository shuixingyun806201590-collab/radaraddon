package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.ai.AiFeud;
import com.yourname.radaraddon.ai.AiMissileTargeting;
import com.yourname.radaraddon.ai.BvrAirPilot;
import com.yourname.radaraddon.ai.BvrRadarGate;
import com.yourname.radaraddon.campaign.CampaignChunks;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * World to {@link TacPicture} for the tactical AI (TAC-1). Targets: the /radar_ai feud rival first, else the nearest VS ship the old
 * fighter AI may also shoot (AiMissileTargeting.stillLegalBvr: IFF, same team, jamming, contact; SCAN_RANGE), kept while still legal and
 * re-chosen every RETARGET ticks. Threat: the AAM aimed at us with the least time to impact inside THREAT_RANGE (same filter as
 * FighterAirPilot.hasInbound), scanned every THREAT_EVERY ticks. Ground: motion-blocking height where the chunk is loaded, else sea level.
 * Top-level class.
 */
public final class TacSense {
	static final int RETARGET = 20, THREAT_EVERY = 5;
	static final double THREAT_RANGE = 1200, MIN_SPAN = 6, AIR_AGL = 20, NEAR_RANGE = 250;

	private TacSense() {
	}

	/** Brain position for the legality checks: the middle of the hull in the shipyard. */
	static BlockPos brainPos(Object ship) {
		AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
		return box == null ? null : BlockPos.containing(box.getCenter());
	}

	static double ground(ServerLevel l, double x, double z) {
		BlockPos col = BlockPos.containing(x, 0, z);
		// Spark 10-25: hasChunkAt passed a chunk still generating under AiFarKeep's tickets and getHeight parked the server thread
		// until it was done (GaPilot -> own -> ground, 8% of the tick). CampaignChunks.loaded (getChunkNow) never waits.
		if (!CampaignChunks.loaded(l, col)) {
			// VSPEED-2: no chunk, but a fast hull's physics may have been given the generator's ground here: read that (NaN otherwise)
			double known = VsPhysics.groundAhead(l, x, z);
			return known > l.getSeaLevel() ? known : l.getSeaLevel();
		}
		return l.getHeight(Heightmap.Types.MOTION_BLOCKING, col.getX(), col.getZ());
	}

	static TacV v(Vec3 a) {
		return a == null ? TacV.ZERO : new TacV(a.x, a.y, a.z);
	}

	/** Fills own state; false when the hull cannot be read this tick. */
	static boolean own(ServerLevel l, Object ship, TacPicture p) {
		Vec3 pos = VsPhysics.worldPos(ship);
		Vec3 nose = TaovAirFlightBridge.noseWorld(l, ship);
		if (pos == null || nose == null) return false;
		Vec3 vel = VsPhysics.pointVelocity(ship, pos);
		p.pos = v(pos);
		p.vel = v(vel);
		p.nose = v(nose);
		p.agl = pos.y - ground(l, pos.x, pos.z);
		double least = p.agl;
		for (int s = 1; s <= (int) TacPlanner.FLOOR_LOOK; s++) {
			TacV at = p.pos.add(p.vel.scale(s));
			least = Math.min(least, at.y - ground(l, at.x, at.z));
		}
		p.aglAhead = least;
		double[] fp = TaovAirFlightBridge.flightParams(l, ship);
		if (fp != null) {
			if (Double.isFinite(fp[0])) p.maxPitch = fp[0];
			if (Double.isFinite(fp[1])) p.maxYaw = fp[1];
			if (Double.isFinite(fp[2])) p.maxTwist = fp[2];
		}
		return true;
	}

	/** Keeps or picks the target; returns its ship id (0 = none) and fills the picture's target fields. */
	static long target(ServerLevel l, Object ship, long sid, long current, boolean repick, TacPicture p) {
		BlockPos brain = brainPos(ship);
		long id = 0L;
		long feud = AiFeud.peer(l, sid);
		if (feud != 0L && VsPhysics.shipById(l, feud) != null) id = feud;
		else if (current != 0L && !repick && legal(l, brain, sid, current)) id = current;
		else if (brain != null) {
			double best = Double.MAX_VALUE;
			for (Object other : VS2ReflectionHelper.getAllShips(l)) {
				long oid = VS2ReflectionHelper.getShipId(other);
				if (oid == sid || oid <= 0L || !VS2ReflectionHelper.isShipInDimension(other, l)) continue;
				AABB box = VS2ReflectionHelper.getShipyardAABB(other);
				if (box == null || Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) < MIN_SPAN) continue;
				Vec3 op = VsPhysics.worldPos(other);
				if (op == null) continue;
				double d = op.distanceToSqr(p.pos.x, p.pos.y, p.pos.z);
				if (d >= best || !legal(l, brain, sid, oid)) continue;
				best = d;
				id = oid;
			}
		}
		Object t = id == 0L ? null : VsPhysics.shipById(l, id);
		Vec3 tp = t == null ? null : VsPhysics.worldPos(t);
		if (tp == null) {
			p.hasTarget = false;
			return 0L;
		}
		p.hasTarget = true;
		p.bodyGap = radius(ship) + radius(t);
		p.tpos = v(tp);
		p.tvel = v(VsPhysics.pointVelocity(t, tp));
		p.targetAir = tp.y - ground(l, tp.x, tp.z) > AIR_AGL;
		return id;
	}

	/** Horizontal half-diagonal of a hull (m), 2-40 (12 when unknown): spacing is measured between hulls, not centres. */
	static double radius(Object ship) {
		AABB b = ship == null ? null : VS2ReflectionHelper.getShipyardAABB(ship);
		return b == null ? 12 : Math.max(2, Math.min(40, Math.hypot(b.getXsize(), b.getZsize()) / 2));
	}

	/** Nearest other hull within NEAR_RANGE (not us, not the target): wingmen and parked hulls we must not fly into. */
	static void near(ServerLevel l, Object ship, long sid, long targetId, TacPicture p) {
		p.hasNear = false;
		double best = NEAR_RANGE * NEAR_RANGE, own = radius(ship);
		for (Object other : VS2ReflectionHelper.getAllShips(l)) {
			long oid = VS2ReflectionHelper.getShipId(other);
			if (oid == sid || oid == targetId || oid <= 0L || !VS2ReflectionHelper.isShipInDimension(other, l)) continue;
			Vec3 op = VsPhysics.worldPos(other);
			if (op == null) continue;
			double d = op.distanceToSqr(p.pos.x, p.pos.y, p.pos.z);
			if (d >= best) continue;
			best = d;
			p.hasNear = true;
			p.npos = v(op);
			p.nvel = v(VsPhysics.pointVelocity(other, op));
			p.nearGap = own + radius(other);
		}
	}

	static boolean legal(ServerLevel l, BlockPos brain, long sid, long id) {
		return brain != null && AiMissileTargeting.stillLegalBvr(l, brain, sid, id, BvrAirPilot.MIN_RANGE, BvrRadarGate.SCAN_RANGE);
	}

	/** Nearest-in-time AAM aimed at us; fills hasThreat / mpos / mvel (m/s). */
	static void threat(ServerLevel l, long sid, TacPicture p) {
		p.hasThreat = false;
		Vec3 own = new Vec3(p.pos.x, p.pos.y, p.pos.z);
		List<Entity> list = VS2ReflectionHelper.getEntitiesSafe(l, new AABB(own, own).inflate(THREAT_RANGE), null);
		double bestTti = Double.MAX_VALUE;
		for (Entity e : list) {
			if (e == null || !e.isAlive()) continue;
			if (IncomingMunitionFilter.ignoreForWarnAndAps(l, sid, own, e)) continue;
			long launch = IncomingMunitionFilter.resolveLaunchShip(l, e);
			if (launch == sid || launch != 0L && TaovAllyIff.isSameTeamOrAlly(l, sid, launch)) continue;
			AamKind kind = AamKind.fromEntity(e);
			if (!kind.isAam() && !AamKind.isAamClassName(e.getClass().getName())) continue;
			TacV mp = v(e.position()), mv = v(e.getDeltaMovement()).scale(20.0);
			TacV rel = mp.sub(p.pos);
			double closing = -mv.sub(p.vel).dot(rel.unit());
			if (closing < 5) continue;
			double tti = rel.len() / closing;
			if (tti < bestTti) {
				bestTti = tti;
				p.hasThreat = true;
				p.mpos = mp;
				p.mvel = mv;
			}
		}
	}
}
