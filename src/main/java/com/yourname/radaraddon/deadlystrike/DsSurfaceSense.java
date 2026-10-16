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
					nearest = other;
					best = self.pos().distanceToSqr(other.pos());
					break;
				}
			}
		}
		DsTargetRef ground = nearest == null ? null
				: new DsTargetRef(dim, "SURFACE", "g" + nearest.id(), now, true, false);
		double range = nearest == null ? Double.NaN : Math.sqrt(best);
		double ax = nearest == null ? Double.NaN : nearest.pos().x;
		double ay = nearest == null ? Double.NaN : nearest.pos().y;
		double az = nearest == null ? Double.NaN : nearest.pos().z;
		double altitude = self == null || self.pos() == null ? Double.NaN : self.pos().y;
		DsSituationSnapshot snap = new DsSituationSnapshot(now, dim, ground, null, false, false, false, false, false,
				Integer.MIN_VALUE, ax, ay, az, false, range, altitude, false, false);
		if (level == null || self == null) {
			return snap;
		}
		Object body = VS2ReflectionHelper.getLoadedShipById(level, self.id());
		Vec3 nose = body == null ? null : VS2ReflectionHelper.getShipNose(body);
		if (nose == null && body != null) nose = VS2ReflectionHelper.getShipForward(body);
		return snap.withJoint(DsJointSense.picture(level, self.id(), body, self.pos(), nose, now, snap));
	}
}
