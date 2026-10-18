package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.ai.TacticalWing;
import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.deadlystrike.v2.DsJointLogic;
import com.yourname.radaraddon.deadlystrike.v2.DsJointView;
import com.yourname.radaraddon.deadlystrike.v2.DsSalvoWindows;
import com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot;
import com.yourname.radaraddon.deadlystrike.v2.DsTailHold;
import com.yourname.radaraddon.deadlystrike.v2.DsTargetRef;
import com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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
		return picture(level, selfId, selfShip, own, nose, now, null);
	}

	/**
	 * @param snap this unit's own situation (held air contact, RWR); enemies it does not hold or see
	 *             never feed the bite rules — no omniscient poses.
	 */
	public static DsJointView picture(ServerLevel level, long selfId, Object selfShip, Vec3 own, Vec3 nose, long now,
			DsSituationSnapshot snap) {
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
		List<Long> ids = new ArrayList<>();
		ids.add(selfId);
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
            DsSituationSnapshot their = DsJointTasks.sharedPicture(level, selfId, other.id());
            boolean visual = own.distanceToSqr(other.pos()) <= DsJointLogic.VISUAL_RANGE * DsJointLogic.VISUAL_RANGE
                    && CiwsVsTargeting.clearLos(level, own, other.pos(), selfId, other.id());
            if (their == null && !visual) continue;
			mates++;
			ids.add(other.id());
			double dist = own.distanceTo(other.pos());
			if (!Double.isFinite(nearest) || dist < nearest) {
				nearest = dist;
			}
			if (their != null && ((their.air != null && their.air.usable(their.dimension, now))
					|| (their.ground != null && their.ground.usable(their.dimension, now)))) {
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
			Vec3 ep = other.pos();
			double dist = own.distanceTo(ep);
			if (!Double.isFinite(dist) || dist > DsJointLogic.BITE_RANGE) {
				DsTailHold.update(selfId, other.id(), false, now);
				continue;
			}
			boolean los = dist <= DsJointLogic.VISUAL_RANGE
					&& CiwsVsTargeting.clearLos(level, own, ep, selfId, other.id());
			// A held id or localized radiation cue does not reveal the enemy's true nose orientation.
            if (!los) continue;
			if (!DsJointLogic.known(holds(snap, other.id(), now), rwrLocalized(snap, other.id()), dist, los)) {
				DsTailHold.update(selfId, other.id(), false, now);
				continue;
			}
			// Rule 1: in my rear hemisphere and pointing at me.
			boolean hit = DsJointLogic.bitten(own.x, own.y, own.z, selfNose.x, selfNose.y, selfNose.z,
					ep.x, ep.y, ep.z, theirNose.x, theirNose.y, theirNose.z, DsJointLogic.BITE_RANGE);
			// Rule 2: sitting in my tail cone, close and in sight, for TAIL_HOLD_TICKS without a break.
			boolean cone = los && DsJointLogic.inTailCone(own.x, own.y, own.z, selfNose.x, selfNose.y, selfNose.z,
					ep.x, ep.y, ep.z, DsJointLogic.TAIL_RANGE, DsJointLogic.TAIL_CONE_DEG);
			long held = DsTailHold.update(selfId, other.id(), cone, now);
			if (!hit && held >= DsJointLogic.TAIL_HOLD_TICKS) hit = true;
			if (hit && !bitten) {
				bitten = true;
				biter = new DsTargetRef(dim, "AIR", Long.toString(other.id()), now, true, false);
			}
		}
		DsTailHold.prune(selfId, now);
		Collections.sort(ids);
		int ordinal = Math.max(0, ids.indexOf(selfId));
		return new DsJointView(key, mates, nearest, engaged, bitten, biter, DsSalvoWindows.inWindow(key, now), ordinal);
	}

	private static boolean holds(DsSituationSnapshot snap, long enemyId, long now) {
		return snap != null && snap.air != null && Long.toString(enemyId).equals(snap.air.id)
				&& snap.air.usable(snap.dimension, now);
	}

	private static boolean rwrLocalized(DsSituationSnapshot snap, long enemyId) {
		return snap != null && snap.rwrLocalized && snap.rwrEmitterShip == enemyId;
	}

	public static void clear() {
		DsSalvoWindows.clear();
		DsTailHold.clearAll();
		com.yourname.radaraddon.deadlystrike.v2.DsMineLines.clear();
	}
}
