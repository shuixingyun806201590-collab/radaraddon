package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.ai.TacticalWing;
import com.yourname.radaraddon.deadlystrike.v2.DsJointLogic;
import com.yourname.radaraddon.deadlystrike.v2.DsJointView;
import com.yourname.radaraddon.deadlystrike.v2.DsSalvoWindows;
import com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot;
import com.yourname.radaraddon.deadlystrike.v2.DsTargetRef;
import com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Builds J1/J3 snapshot fields from already-visible ship poses and each unit's own target.
 * Does not read missile NBT or radiation tables.
 */
public final class DsJointSense {
	private DsJointSense() {
	}

	public static DsJointView picture(ServerLevel level, long selfId, Object selfShip, Vec3 own, Vec3 nose, long now) {
		if (level == null || selfId <= 0L || own == null) {
			return DsJointView.NONE;
		}
		String dim = level.dimension().location().toString();
		long team = TacticalWing.team(level, selfId);
		String key = dim + "|" + team;
		int mates = 0;
		double nearest = Double.NaN;
		boolean engaged = false;
		boolean bitten = false;
		DsTargetRef biter = null;
		Vec3 selfNose = nose;
		if (selfNose == null && selfShip != null) {
			selfNose = VS2ReflectionHelper.getShipNose(selfShip);
			if (selfNose == null) selfNose = VS2ReflectionHelper.getShipForward(selfShip);
		}
		if (selfNose == null) selfNose = Vec3.ZERO;
		for (VsShipCache.CachedShip other : VsShipCache.all(level)) {
			if (other == null || other.id() <= 0L || other.id() == selfId || other.pos() == null) {
				continue;
			}
			if (TacticalWing.team(level, other.id()) != team) {
				continue;
			}
			mates++;
			double dist = own.distanceTo(other.pos());
			if (!Double.isFinite(nearest) || dist < nearest) {
				nearest = dist;
			}
			DsSituationSnapshot their = DsV2Bindings.situation(other.id());
			if (their != null && ((their.air != null && their.air.usable(their.dimension, their.gameTime))
					|| (their.ground != null && their.ground.usable(their.dimension, their.gameTime)))) {
				engaged = true;
			}
		}
		for (VsShipCache.CachedShip other : VsShipCache.all(level)) {
			if (other == null || other.id() <= 0L || other.id() == selfId || other.pos() == null) {
				continue;
			}
			if (TacticalWing.team(level, other.id()) == team) {
				continue;
			}
			Object body = VS2ReflectionHelper.getLoadedShipById(level, other.id());
			Vec3 theirNose = body == null ? null : VS2ReflectionHelper.getShipNose(body);
			if (theirNose == null && body != null) theirNose = VS2ReflectionHelper.getShipForward(body);
			if (theirNose == null) continue;
			int kind = DsContactKind.of(level, selfId, other.id(), body, other.pos(), 48);
			if (!DsContactKind.air(kind)) continue;
			if (DsJointLogic.bitten(own.x, own.y, own.z, selfNose.x, selfNose.y, selfNose.z,
					other.pos().x, other.pos().y, other.pos().z, theirNose.x, theirNose.y, theirNose.z,
					DsJointLogic.BITE_RANGE)) {
				bitten = true;
				biter = new DsTargetRef(dim, "AIR", Long.toString(other.id()), now, true, false);
				break;
			}
		}
		return new DsJointView(key, mates, nearest, engaged, bitten, biter, DsSalvoWindows.inWindow(key, now));
	}

	public static void clear() {
		DsSalvoWindows.clear();
	}
}
