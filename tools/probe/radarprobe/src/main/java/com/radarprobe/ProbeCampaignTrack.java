package com.radarprobe;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** One campaign logical shot followed by ProbeCampaign (server thread only; top-level data class, project rule). */
final class ProbeCampaignTrack {
	final UUID id;
	final long seenTick;
	String type = "?", unitKind = "", representation = "";
	long source, target, firstAge, age, minAge = -1, missedAge = -1, lastTick;
	int blindMax;
	Vec3 firstPos, lastPos;
	double startDist = Double.NaN, minDist = Double.MAX_VALUE, endDist = Double.NaN, hpFirst = Double.NaN, hpLast = Double.NaN;
	boolean destroyed, unitGone, impactPending, endedSeen;

	ProbeCampaignTrack(UUID id, long tick) {
		this.id = id;
		this.seenTick = tick;
	}
}
