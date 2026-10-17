package com.yourname.radaraddon.ai.acm.train;

import com.yourname.radaraddon.ai.acm.AcmGenome;
import com.yourname.radaraddon.ai.acm.AcmTier;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Occasional champion meet: after every {@link #EVERY} completed generations (when at least two champions
 * exist), play them against each other. Format from the meet seed:
 * <ul>
 *   <li>1v1: each pair among the last {@link #MAX_1V1} champions, once (A blue vs B red)</li>
 *   <li>2v2: last 4 as two pairs (when 4+ exist)</li>
 *   <li>3v3: last 6 as two trios (when 6+ exist)</li>
 * </ul>
 * Team meets put different-generation champions on the same side so a shared kill credits every teammate.
 * Pure, top-level.
 */
public final class AcmTrainHall {
	public static final int EVERY = 2;
	public static final int MAX_1V1 = 4;

	private AcmTrainHall() {
	}

	public static boolean due(int completedGens) {
		return completedGens >= 2 && completedGens % EVERY == 0;
	}

	public static int planCount(List<Map<String, Object>> hall, long runSeed, int meetId) {
		return plans(hall, runSeed, meetId).size();
	}

	public static List<AcmTrainPlan> plans(List<Map<String, Object>> hall, long runSeed, int meetId) {
		List<AcmTrainPlan> out = new ArrayList<AcmTrainPlan>();
		List<AcmGenome> gs = recent(hall);
		int n = gs.size();
		if (n < 2) return out;
		int fmt = pickFormat(runSeed, meetId, n);
		if (fmt == 2 && n >= 4) {
			int i0 = n - 4;
			out.add(team(meetId, 0, seed(runSeed, meetId, 0), 2,
					new AcmGenome[] {gs.get(i0), gs.get(i0 + 1)},
					new AcmGenome[] {gs.get(i0 + 2), gs.get(i0 + 3)}));
			return out;
		}
		if (fmt == 3 && n >= 6) {
			int i0 = n - 6;
			out.add(team(meetId, 0, seed(runSeed, meetId, 0), 3,
					new AcmGenome[] {gs.get(i0), gs.get(i0 + 1), gs.get(i0 + 2)},
					new AcmGenome[] {gs.get(i0 + 3), gs.get(i0 + 4), gs.get(i0 + 5)}));
			return out;
		}
		int m = Math.min(MAX_1V1, n);
		int base = n - m;
		int pair = 0;
		for (int i = 0; i < m; i++) {
			for (int j = i + 1; j < m; j++) {
				out.add(pair1(meetId, pair, seed(runSeed, meetId, pair), gs.get(base + i), gs.get(base + j)));
				pair++;
			}
		}
		return out;
	}

	public static int pickFormat(long runSeed, int meetId, int n) {
		int options = 1;
		if (n >= 4) options++;
		if (n >= 6) options++;
		int k = new AcmRng(runSeed + 880000L + meetId).nextInt(options);
		if (k == 0) return 1;
		if (k == 1 && n >= 4) return 2;
		if (n >= 6) return 3;
		if (n >= 4) return 2;
		return 1;
	}

	private static long seed(long runSeed, int meetId, int pair) {
		return runSeed + 900000L + meetId * 1000L + pair;
	}

	private static AcmTrainPlan pair1(int meetId, int pair, long seed, AcmGenome a, AcmGenome b) {
		return new AcmTrainPlan(meetId, pair, 0, 0, seed, a, true, b, 1, true, null, null);
	}

	private static AcmTrainPlan team(int meetId, int pair, long seed, int perSide, AcmGenome[] blue,
			AcmGenome[] red) {
		AcmGenome leadB = blue != null && blue.length > 0 ? blue[0] : AcmGenome.defaults();
		AcmGenome leadR = red != null && red.length > 0 ? red[0] : AcmGenome.defaults();
		return new AcmTrainPlan(meetId, pair, 0, 0, seed, leadB, true, leadR, perSide, true, blue, red);
	}

	static List<AcmGenome> recent(List<Map<String, Object>> hall) {
		List<AcmGenome> out = new ArrayList<AcmGenome>();
		if (hall == null) return out;
		for (int i = 0; i < hall.size(); i++) {
			Map<String, Object> e = hall.get(i);
			if (e == null) continue;
			Object g = e.get("genome");
			if (g instanceof Map) {
				out.add(AcmGenome.fromMap((Map<?, ?>) g, AcmTier.MIXED, "hall-g" + i));
			}
		}
		return out;
	}
}
