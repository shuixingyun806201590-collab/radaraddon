package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.ActiveMissileSnap;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.ai.AiRwrBand;
import com.yourname.radaraddon.ai.AiRwrKind;
import com.yourname.radaraddon.ai.AiRwrPicture;
import com.yourname.radaraddon.ai.AiRwrSense;
import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.deadlystrike.DsContactKind;
import com.yourname.radaraddon.deadlystrike.DsNoxesSpar;
import com.yourname.radaraddon.flight.MunitionKinematics;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Minecraft side of ACM perception: turns the world into fair reports for {@link AcmPerception} and
 * {@link AcmThreat}. Visual = enemy aircraft within 2000 blocks with clear line of sight (true position, only
 * while visible); RWR = AiRwrSense (player-equivalent sampler); missiles = burning motor plumes within 1500
 * blocks with line of sight, kinematics only. Own radar lives in {@link AcmRadar}; datalink in
 * {@link AcmDatalink}. Never reads other ships' brains, targets, or missile guidance data.
 */
public final class AcmSense {
	public static final int VISUAL_EVERY = 10;
	public static final int VISUAL_MAX = 6;
	public static final int MISSILE_EVERY = 4;
	public static final int MISSILE_MAX = 8;
	public static final int MISSILE_RAYS = 4;

	private AcmSense() {
	}

	public static boolean hostile(ServerLevel sl, long myId, long id) {
		if (id <= 0L || id == myId) return false;
		return DsNoxesSpar.rivals(sl, myId, id)
				|| !(IffRegistry.isFriend(sl, myId, id) || TaovAllyIff.isSameTeamOrAlly(sl, myId, id));
	}

	public static boolean airborne(ServerLevel sl, long myId, long id, Vec3 pos, double ownMps) {
		Object him = VS2ReflectionHelper.getLoadedShipById(sl, id);
		if (him == null) return false;
		return DsContactKind.air(DsContactKind.of(sl, myId, id, him, pos, ownMps));
	}

	public static boolean clearLos(ServerLevel sl, Vec3 from, Vec3 to, long myId, long targetId) {
		try {
			return CiwsVsTargeting.clearLos(sl, from, to, myId, targetId);
		} catch (Throwable t) {
			return false;
		}
	}

	/** Own state; null when the ship has no usable pose. Velocity is VS m/s, converted to blocks/tick. */
	public static AcmSelf self(ServerLevel sl, Object ship, Vec3 own, long myId, long tick, int team, double groundY) {
		if (ship == null || own == null) return null;
		Vec3 nose = VS2ReflectionHelper.getShipNose(ship);
		if (nose == null) nose = VS2ReflectionHelper.getShipForward(ship);
		if (nose == null || nose.lengthSqr() < 1.0e-8) nose = new Vec3(0.0, 0.0, 1.0);
		nose = nose.normalize();
		Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
		if (vel == null) vel = Vec3.ZERO;
		Vec3 v = vel.scale(1.0 / 20.0);
		return new AcmSelf(own.x, own.y, own.z, v.x, v.y, v.z, nose.x, nose.y, nose.z, v.length(), groundY,
				tick, myId, team);
	}

	public static void visual(ServerLevel sl, long myId, Vec3 own, double ownMps, AcmPerception perception,
			long now, int tickCounter) {
		if ((tickCounter % VISUAL_EVERY) != 0 || own == null) return;
		int checked = 0;
		List<VsShipCache.CachedShip> near = VsShipCache.queryAround(sl, own, AcmPerception.VISUAL_RANGE,
				Double.NEGATIVE_INFINITY);
		for (VsShipCache.CachedShip s : near) {
			if (checked >= VISUAL_MAX) break;
			long id = s.id();
			if (id == myId || id <= 0L || !hostile(sl, myId, id)) continue;
			Object him = VS2ReflectionHelper.getLoadedShipById(sl, id);
			if (him == null) continue;
			Vec3 p = VS2ReflectionHelper.getRawPositionInWorld(him);
			if (p == null) p = s.predictedPos(now);
			if (p == null) continue;
			double range = own.distanceTo(p);
			if (range > AcmPerception.VISUAL_RANGE) continue;
			if (!DsContactKind.air(DsContactKind.of(sl, myId, id, him, p, ownMps))) continue;
			checked++;
			if (!AcmPerception.visualAllowed(range, clearLos(sl, own, p, myId, id))) continue;
			Vec3 vel = VS2ReflectionHelper.getShipVelocity(him);
			if (vel == null) vel = Vec3.ZERO;
			Vec3 nose = VS2ReflectionHelper.getShipNose(him);
			if (nose == null) nose = VS2ReflectionHelper.getShipForward(him);
			double nx = Double.NaN;
			double ny = Double.NaN;
			double nz = Double.NaN;
			if (nose != null && nose.lengthSqr() > 1.0e-8) {
				Vec3 n = nose.normalize();
				nx = n.x;
				ny = n.y;
				nz = n.z;
			}
			perception.observe(new AcmObservation(id, p.x, p.y, p.z, vel.x / 20.0, vel.y / 20.0, vel.z / 20.0,
					nx, ny, nz, AcmPerception.VISUAL_SIGMA, AcmObservation.VISUAL, now));
		}
	}

	public static AcmRwr rwr(ServerLevel sl, long myId, Vec3 own, Vec3 velMps, long now) {
		if (own == null) return AcmRwr.NONE;
		AiRwrPicture p = AiRwrSense.sense(sl, myId, own, velMps == null ? Vec3.ZERO : velMps, now);
		if (p == null) return AcmRwr.NONE;
		int kind = p.kind() == AiRwrKind.FCR ? AcmRwr.KIND_FCR : p.kind() == AiRwrKind.SEARCH ? AcmRwr.KIND_SEARCH
				: AcmRwr.KIND_NONE;
		AiRwrBand b = p.rangeBand();
		int band = b == AiRwrBand.NEAR ? AcmRwr.BAND_NEAR : b == AiRwrBand.MID ? AcmRwr.BAND_MID
				: b == AiRwrBand.FAR ? AcmRwr.BAND_FAR : AcmRwr.BAND_UNKNOWN;
		return new AcmRwr(kind, p.sector8(), p.bearingDeg(), p.locked(), p.inboundMissile(), p.localized(),
				p.emitterShipId(), band, now);
	}

	/** Feeds missile sightings; AcmThreat decides what is actually visible and inbound. */
	public static void missiles(ServerLevel sl, long myId, Vec3 own, AcmThreat threat, long now, int tickCounter) {
		if ((tickCounter % MISSILE_EVERY) != 0 || own == null) return;
		int seen = 0;
		int rays = 0;
		for (ActiveMissileSnap snap : ActiveMissileIndex.query(sl, own, AcmThreat.VISUAL_RANGE)) {
			if (seen >= MISSILE_MAX) break;
			Entity e = ActiveMissileIndex.resolve(sl, snap.id());
			if (e == null || !e.isAlive() || e.isRemoved()) continue;
			AamKind aam = AamKind.fromEntity(e);
			int kind = AcmSpecs.ofAam(aam);
			if (kind == AcmKinds.NONE) continue;
			// Own / friendly launches (shooter IFF only; nothing about where the missile is going).
			if (IncomingMunitionFilter.ignoreForWarnAndAps(sl, myId, own, e)) continue;
			Vec3 p = MunitionKinematics.worldPos(e);
			Vec3 v = MunitionKinematics.worldDelta(e);
			if (p == null || v == null) continue;
			double range = own.distanceTo(p);
			boolean burning = e.tickCount < MissileFlightProfiles.forEntity(e).burnTicks();
			boolean los = false;
			if (burning && range <= AcmThreat.VISUAL_RANGE && rays < MISSILE_RAYS) {
				rays++;
				los = clearLos(sl, own, p, myId, 0L);
			}
			seen++;
			threat.observe(new AcmMissileSighting(e.getId(), p.x, p.y, p.z, v.x, v.y, v.z, kind, burning, los, now),
					own.x, own.y, own.z);
		}
	}
}
