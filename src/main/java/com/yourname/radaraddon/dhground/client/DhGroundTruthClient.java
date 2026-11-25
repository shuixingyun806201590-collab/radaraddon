package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTruthApply;
import com.yourname.radaraddon.dhground.DhGroundTruthPacket;
import com.yourname.radaraddon.dhground.DhGroundSurfaceRule;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * FM2-1b (11-25): the true columns (L0) the server sent, waiting for the mesh to lay them into its tiles (DhGroundTruthApply,
 * the client's render side: DhGroundMesh puts the new tiles in, marks the tiers, morphs). Client thread in, client thread out.
 */
public final class DhGroundTruthClient {
	private DhGroundTruthClient() {
	}

	/** Columns waiting, oldest first, with the world (its name, hashed) they are of. */
	public static final ConcurrentLinkedQueue<Object[]> PENDING = new ConcurrentLinkedQueue<>();
	/** Columns waiting at the most (the oldest go past it; counted). */
	public static final int MOST = 65536;
	public static long received, droppedOver;
	private static int waiting;

	static void received(DhGroundTruthPacket m) {
		for (int i = 0; i < m.size(); i++) {
			if (waiting >= MOST) {
				PENDING.poll();
				waiting--;
				droppedOver++;
			}
			// Use already-transmitted flags, no protocol change. A confirmed
			// treeless or wet L0 column vetoes a stale DH crown at that point.
			int crown = !DhGroundCanopy.ENABLED ? DhGroundTruthApply.CROWN_UNKNOWN :
				(m.water[i] != DhGroundSurfaceRule.NO_WATER || (m.flags[i] & DhGroundSurfaceRule.F_LEAVES)==0)
				? DhGroundSurfaceRule.NO_WATER : DhGroundTruthApply.CROWN_PRESENT_UNKNOWN;
			PENDING.add(new Object[] {m.world, new DhGroundTruthApply.Column(m.x[i], m.z[i], m.ground[i], m.water[i], DhGroundTruthApply.L0,crown)});
			waiting++;
			received++;
		}
	}

	/** The next waiting column ({world, Column}), or null. */
	public static Object[] next() {
		Object[] c = PENDING.poll();
		if (c != null) waiting--;
		return c;
	}

	public static void clear() {
		PENDING.clear();
		waiting = 0;
	}
}
