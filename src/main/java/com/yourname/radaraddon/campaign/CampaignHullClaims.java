package com.yourname.radaraddon.campaign;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * CZ-2: one hull, one campaign unit. No world types: CampaignBodies.reclaimHulls feeds it every schedule pass, test_campaign_hull_claims.py
 * runs it on the latest.log 14:02-14:12 case (ch53-2 transport still holding ship 689 that TAOV had parked and then built a jh17 on).
 */
public final class CampaignHullClaims {
	/** The unit keeps what it holds (or holds nothing). */
	public static final int KEEP = 0;
	/** Live real unit on a hull TAOV lists as free: back to virtual, the hull is TAOV's. */
	public static final int LOSE_POOLED = 1;
	/** Live real unit on a hull another unit flies: back to virtual, the hull stays as it is. */
	public static final int LOSE_TAKEN = 2;
	/** Dead unit: only forgets the id (its cleanup would delete the hull from under its new owner). */
	public static final int FORGET = 3;

	private CampaignHullClaims() {
	}

	/**
	 * A verdict per unit, same order. ship[i] <= 0 holds nothing; a virtual unit is left alone. A live real unit on a parked hull loses it to
	 * the pool. Of several live real units on one hull, the one whose slug the hull carries keeps it, else the first met. A dead unit forgets
	 * a hull that is parked or that a live real unit keeps.
	 */
	public static int[] judge(long[] ship, boolean[] alive, boolean[] real, boolean[] slugged, Set<Long> parked) {
		int n = ship.length;
		int[] out = new int[n];
		Map<Long, Integer> holder = new HashMap<>();
		for (int i = 0; i < n; i++) {
			if (ship[i] <= 0 || !alive[i] || !real[i]) continue;
			if (parked.contains(ship[i])) {
				out[i] = LOSE_POOLED;
				continue;
			}
			Integer prior = holder.putIfAbsent(ship[i], i);
			if (prior == null) continue;
			int keep = slugged[i] && !slugged[prior] ? i : prior;
			holder.put(ship[i], keep);
			out[keep == i ? prior : i] = LOSE_TAKEN;
		}
		for (int i = 0; i < n; i++) {
			if (ship[i] > 0 && !alive[i] && (parked.contains(ship[i]) || holder.containsKey(ship[i]))) out[i] = FORGET;
		}
		return out;
	}
}
