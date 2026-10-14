package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot;
import com.yourname.radaraddon.deadlystrike.v2.DsTargetRef;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;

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
			for (VsShipCache.CachedShip other : VsShipCache.all(level)) {
				if (other == null || other.id() == self.id() || other.pos() == null) continue;
				double distance = self.pos().distanceToSqr(other.pos());
				if (distance < best) {
					best = distance;
					nearest = other;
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
		return new DsSituationSnapshot(now, dim, ground, null, false, false, false, false, false, Integer.MIN_VALUE,
				ax, ay, az, false, range, altitude, false, false);
	}
}
