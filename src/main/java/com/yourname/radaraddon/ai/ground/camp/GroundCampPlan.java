package com.yourname.radaraddon.ai.ground.camp;

/**
 * GV-5 L8 real / virtual decision, one call a second for all campaign tank platoons (a platoon changes representation as a whole, so its
 * GV-2 formation and GV-4 share stay intact):
 * <ul>
 * <li>a real platoon goes virtual when every player has been beyond {@link GroundCampRules#liveFar} for {@link GroundCampRules#farHoldTicks},
 * none of it fights and it was not hit for {@link GroundCampRules#keepAfterHitTicks} (hysteresis: real at ≤ liveNear, virtual only past liveFar);</li>
 * <li>a virtual platoon becomes real when a player is within {@link GroundCampRules#liveNear}, nearest first, while the real tanks stay within
 * {@link GroundCampRules#maxLive}; a platoon that does not fit may take the slots of one real platoon that is idle and out past liveNear;</li>
 * <li>a platoon in a build / attach, or backing off after a failed build ({@code retryAt}), keeps what it is.</li>
 * </ul>
 * Pure Java (arrays in, decisions out), top-level class.
 */
public final class GroundCampPlan {
	public static final int KEEP = 0, MATERIALIZE = 1, VIRTUALIZE = 2;

	private GroundCampPlan() {
	}

	/** Horizontal distance from (x, z) to the nearest player (+∞ without players). */
	public static double nearest(double x, double z, double[] playerX, double[] playerZ, int nPlayers) {
		double best = Double.POSITIVE_INFINITY;
		for (int i = 0; i < nPlayers; i++) best = Math.min(best, Math.hypot(playerX[i] - x, playerZ[i] - z));
		return best;
	}

	/**
	 * @param px        platoon positions (real: its tanks' centre; virtual: the virtual leader)
	 * @param members   tanks in each platoon (alive)
	 * @param live      platoon is real (all its live members have hulls)
	 * @param busy      a build or attach is in flight
	 * @param fighting  any member in a GV-4 fighting mode
	 * @param lastHit   game tick of the last hit on any member
	 * @param farSince  in / out: tick since when the real platoon has had no player within liveFar (−1 = not)
	 * @param retryAt   no materialisation before this tick (failed build backoff)
	 * @param liveCount real tanks now (and tanks being built)
	 */
	public static int[] decide(GroundCampRules r, long now, int nP, double[] px, double[] pz, int[] members, boolean[] live, boolean[] busy,
			boolean[] fighting, long[] lastHit, long[] farSince, long[] retryAt, int liveCount, double[] playerX, double[] playerZ, int nPlayers) {
		double[] dist = new double[nP];
		for (int p = 0; p < nP; p++) dist[p] = nearest(px[p], pz[p], playerX, playerZ, nPlayers);
        return byDistance(r,now,nP,members,live,busy,fighting,lastHit,farSince,retryAt,liveCount,dist);
    }

    public static int[] byDistance(GroundCampRules r,long now,int nP,int[] members,boolean[] live,boolean[] busy,
            boolean[] fighting,long[] lastHit,long[] farSince,long[] retryAt,int liveCount,double[] dist){
        int[] out=new int[nP];
		int count = liveCount;
		for (int p = 0; p < nP; p++) {
			if (!live[p] || busy[p]) continue;
			if (dist[p] <= r.liveFar) {
				farSince[p] = -1;
				continue;
			}
			if (farSince[p] < 0) farSince[p] = now;
			if (now - farSince[p] >= r.farHoldTicks && idle(r, now, fighting[p], lastHit[p])) {
				out[p] = VIRTUALIZE;
				count -= members[p];
			}
		}
		boolean swapped = false;
		while (true) {
			int best = -1;
			for (int p = 0; p < nP; p++) {
				if (live[p] || busy[p] || out[p] != KEEP || members[p] <= 0 || now < retryAt[p] || dist[p] > r.liveNear) continue;
				if (best < 0 || dist[p] < dist[best]) best = p;
			}
			if (best < 0) break;
			if (count + members[best] > r.maxLive && !swapped) {
				int give = -1;
				for (int p = 0; p < nP; p++) {
					if (!live[p] || busy[p] || out[p] != KEEP || dist[p] <= (r.farHoldTicks==0?r.liveFar:r.liveNear) || dist[p] <= dist[best] || !idle(r, now, fighting[p], lastHit[p])) continue;
					if (count - members[p] + members[best] > r.maxLive) continue;
					if (give < 0 || dist[p] > dist[give]) give = p;
				}
				if (give >= 0) {
					out[give] = VIRTUALIZE;
					count -= members[give];
					swapped = true;
				}
			}
			if (count + members[best] > r.maxLive) {
				out[best] = -1;   // does not fit this round: excluded from the scan, reported as KEEP below
				continue;
			}
			out[best] = MATERIALIZE;
			count += members[best];
		}
		for (int p = 0; p < nP; p++) if (out[p] < 0) out[p] = KEEP;
		return out;
	}

	static boolean idle(GroundCampRules r, long now, boolean fighting, long lastHit) {
		return !fighting && now - lastHit >= r.keepAfterHitTicks;
	}
}
