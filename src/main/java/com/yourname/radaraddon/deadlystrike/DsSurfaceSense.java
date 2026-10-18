package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.ai.AiMissileTargeting;
import com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot;
import com.yourname.radaraddon.deadlystrike.v2.DsTargetRef;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Surface snapshot from the ship cache. Does not scan every ship in the world. */
public final class DsSurfaceSense {
	private DsSurfaceSense() {
	}

	public static DsSituationSnapshot of(ServerLevel level, VsShipCache.CachedShip self) {
		long now = level == null ? 0L : level.getGameTime();
		String dim = level == null ? "minecraft:overworld" : level.dimension().location().toString();
		VsShipCache.CachedShip nearest = null;
		double best = Double.MAX_VALUE;
		if (level != null && self != null && self.pos() != null) {
			DsEngagePolicy policy = DsPolicyStore.policy(self.id());
			long picked = policy == null ? 0L : AiMissileTargeting.pickBvrShip(level,
					BlockPos.containing(self.pos()), self.id(), policy.minRange, policy.maxRange);
			if (picked > 0L) {
				for (VsShipCache.CachedShip other : VsShipCache.all(level)) {
					if (other == null || other.id() != picked || other.pos() == null) continue;
					if (self.pos().distanceTo(other.pos()) > com.yourname.radaraddon.ai.acm.AcmPerception.VISUAL_RANGE
                            || !com.yourname.radaraddon.ai.acm.AcmSense.clearLos(level, self.pos(), other.pos(), self.id(), other.id())) continue;
					nearest = other;
					best = self.pos().distanceToSqr(other.pos());
					break;
				}
			}
		}
        boolean airborne = nearest != null && DsContactKind.air(DsContactKind.of(level, self.id(), nearest.id(),
                VS2ReflectionHelper.getLoadedShipById(level, nearest.id()), nearest.pos(), 0));
		DsTargetRef ground = nearest == null || airborne ? null
				: new DsTargetRef(dim, "SURFACE", "g" + nearest.id(), now, true, false);
        DsTargetRef air = nearest == null || !airborne ? null : new DsTargetRef(dim, "AIR", Long.toString(nearest.id()), now, true, false);
		double range = nearest == null ? Double.NaN : Math.sqrt(best);
		double ax = nearest == null ? Double.NaN : nearest.pos().x;
		double ay = nearest == null ? Double.NaN : nearest.pos().y;
		double az = nearest == null ? Double.NaN : nearest.pos().z;
		double altitude = self == null || self.pos() == null ? Double.NaN : self.pos().y;
		DsSituationSnapshot snap = new DsSituationSnapshot(now, dim, ground, air, false, false, false, false, false,
				Integer.MIN_VALUE, ax, ay, az, false, range, altitude, false, false);
		if (level == null || self == null) {
			return snap;
		}
		Object body = VS2ReflectionHelper.getLoadedShipById(level, self.id());
		Vec3 nose = body == null ? null : VS2ReflectionHelper.getShipNose(body);
		if (nose == null && body != null) nose = VS2ReflectionHelper.getShipForward(body);
		Vec3 own = self.pos();
		com.yourname.radaraddon.ai.AiRwrPicture rwr = own == null ? com.yourname.radaraddon.ai.AiRwrPicture.none(now)
				: com.yourname.radaraddon.ai.AiRwrSense.sense(level, self.id(), own, Vec3.ZERO, now);
		int rwrCode = rwr.kind() == com.yourname.radaraddon.ai.AiRwrKind.FCR ? 2
				: rwr.kind() == com.yourname.radaraddon.ai.AiRwrKind.SEARCH ? 1 : 0;
		snap = new DsSituationSnapshot(now, dim, ground, air, false, false, false, false, false,
				Integer.MIN_VALUE, ax, ay, az, rwr.inboundMissile(), range, altitude, false, false,
				rwr.threatLevel(), rwrCode, rwr.sector8(), rwr.localized(), rwr.emitterShipId());
		snap = snap.withJoint(DsJointSense.picture(level, self.id(), body, own, nose, now, snap));
		double rel = Double.NaN;
		if (rwr.kind() != com.yourname.radaraddon.ai.AiRwrKind.NONE && nose != null && Math.hypot(nose.x, nose.z) > 1.0e-6) {
			double bear = Double.isFinite(rwr.bearingDeg()) ? rwr.bearingDeg()
					: rwr.sector8() >= 0 ? rwr.sector8() * 45.0 : Double.NaN;
			if (Double.isFinite(bear)) {
				rel = com.yourname.radaraddon.deadlystrike.v2.DsFanLogic.wrapDeg(bear - Math.toDegrees(Math.atan2(nose.z, nose.x)));
			}
		}
		boolean empty = true;
		boolean tube = false;
		for (DsWeaponSlot slot : DsLoadoutScan.of(level, self.id()).slots) {
			if ((slot.airMine() || slot.mineRail()) && slot.loaded) empty = false;
			if (slot.torpedo()) tube = true;
		}
		// Envelope scan is per tick; only a ship that carries a torpedo tube needs it.
		boolean env = tube && body != null && own != null
				&& com.yourname.radaraddon.torpedo.TorpedoOps.envelopeOk(level, body, own);
		boolean fan = own != null && nose != null && nearest != null
				&& com.yourname.radaraddon.deadlystrike.v2.DsFanLogic.bearingOk(nose.x, nose.z,
						nearest.pos().x - own.x, nearest.pos().z - own.z, snap.joint.teamOrdinal, snap.joint.teamSize(),
						com.yourname.radaraddon.deadlystrike.v2.DsFanLogic.SPAN_DEG);
		int line = own == null ? 0
				: com.yourname.radaraddon.deadlystrike.v2.DsMineLines.occupying(snap.joint.teamKey, own.x, own.z);
		return snap.withExtra(new com.yourname.radaraddon.deadlystrike.v2.DsSenseExtra(rel, env, empty,
				line > 0 ? line : Double.NaN, fan));
	}
}
