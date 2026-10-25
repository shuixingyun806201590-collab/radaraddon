package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.ai.AiMissileTargeting;
import com.yourname.radaraddon.campaign.CampaignAiPilots;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What the attack-helicopter AI looks for (HA-1), from loaded hulls and players only. Ground / sea targets are GaSense.scan's (hostile
 * by the same IFF rules; players on foot only for rseji-rk); hostile hulls in the air (rseji-aa) are those GaSense leaves out (more than
 * GaSense.GROUND_AGL m over the ground). A campaign hull (CZ-1) takes GaSense's campaign rule here too. Top-level class.
 */
final class HeliSense {
	static final double AIR_SCAN = 1500, MIN_SPAN = 4, MIN_RANGE = 50;

	private HeliSense() {
	}

	/** Nearest hostile VS hull in the air within AIR_SCAN m, or null. */
	static GaTarget air(ServerLevel l, Object ship, long sid, Vec3 own) {
		BlockPos brain = TacSense.brainPos(ship);
		if (brain == null || own == null) return null;
		GaTarget best = null;
		boolean campaign = CampaignAiPilots.flies(sid);
		for (Object other : VS2ReflectionHelper.getAllShips(l)) {
			long oid = VS2ReflectionHelper.getShipId(other);
			if (oid == sid || oid <= 0L || !VS2ReflectionHelper.isShipInDimension(other, l)) continue;
			AABB box = VS2ReflectionHelper.getShipyardAABB(other);
			if (box == null || Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) < MIN_SPAN) continue;
			Vec3 op = VsPhysics.worldPos(other);
			if (op == null) continue;
			double d = op.distanceTo(own);
			if (d > AIR_SCAN || (best != null && d >= best.dist) || op.y - TacSense.ground(l, op.x, op.z) <= GaSense.GROUND_AGL) continue;
			if (campaign ? d < MIN_RANGE || !CampaignAiPilots.legalShip(l, sid, oid) : !AiMissileTargeting.stillLegalBvr(l, brain, sid, oid, MIN_RANGE, AIR_SCAN)) continue;
			best = new GaTarget(oid, null, op, VsPhysics.pointVelocity(other, op), d);
		}
		return best;
	}

	/** Largest span of a hull target (m; 1 for a player): BIG_SPAN and up gets a gun run straight away ("血量高"). */
	static double span(ServerLevel l, GaTarget g) {
		if (g == null || g.shipId <= 0) return 1;
		Object s = VsPhysics.shipById(l, g.shipId);
		AABB box = s == null ? null : VS2ReflectionHelper.getShipyardAABB(s);
		return box == null ? 12 : Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize()));
	}
}
