package com.yourname.radaraddon.ai.acm.train;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One valid (non-ABORT) training round seen from the candidate side (BLUE). Numbers come from the bench
 * tallies (BenchTally kills/losses, BenchAcmTally AAM / inbound / engagement columns of -acm.csv) or, offline,
 * from the duel simulator. Immutable, pure, top-level.
 */
public final class AcmRoundResult {
	/** Enemy craft destroyed (BenchTally.blueKills). */
	public final int kills;
	/** Own craft lost (BenchTally.blueLosses). */
	public final int losses;
	/** Own AAMs launched (-acm.csv blueAamLaunched); offline: gun-solution attempts. */
	public final int launched;
	/** Own AAMs that hit (blueAamHits); offline: attempts that became a kill. */
	public final int hits;
	/** Enemy missiles inbound on us (blueInboundEvents); offline: enemy attempts. */
	public final int inbound;
	/** Of those, survived (blueInboundSurvived). */
	public final int survived;
	/** Ticks with any own craft within engagement range of an enemy (blueEngagementTicks). */
	public final int engagementTicks;
	/** FIGHT ticks of the round. */
	public final int fightTicks;
	/** Opponent was the previous champion genome (else the legacy brain). */
	public final boolean vsChampion;

	public AcmRoundResult(int kills, int losses, int launched, int hits, int inbound, int survived,
			int engagementTicks, int fightTicks, boolean vsChampion) {
		this.kills = Math.max(0, kills);
		this.losses = Math.max(0, losses);
		this.launched = Math.max(0, launched);
		this.hits = Math.max(0, Math.min(hits, Math.max(0, launched)));
		this.inbound = Math.max(0, inbound);
		this.survived = Math.max(0, Math.min(survived, Math.max(0, inbound)));
		this.engagementTicks = Math.max(0, engagementTicks);
		this.fightTicks = Math.max(0, fightTicks);
		this.vsChampion = vsChampion;
	}

	/** Never fought at all: no shot, no kill, never inside engagement range. */
	public boolean neverEngaged() {
		return launched == 0 && kills == 0 && engagementTicks == 0;
	}

	public Map<String, Object> toMap() {
		Map<String, Object> m = new LinkedHashMap<String, Object>();
		m.put("kills", Integer.valueOf(kills));
		m.put("losses", Integer.valueOf(losses));
		m.put("launched", Integer.valueOf(launched));
		m.put("hits", Integer.valueOf(hits));
		m.put("inbound", Integer.valueOf(inbound));
		m.put("survived", Integer.valueOf(survived));
		m.put("engagementTicks", Integer.valueOf(engagementTicks));
		m.put("fightTicks", Integer.valueOf(fightTicks));
		m.put("vsChampion", Boolean.valueOf(vsChampion));
		return m;
	}

	public static AcmRoundResult fromMap(Map<?, ?> m) {
		return new AcmRoundResult(i(m, "kills"), i(m, "losses"), i(m, "launched"), i(m, "hits"), i(m, "inbound"),
				i(m, "survived"), i(m, "engagementTicks"), i(m, "fightTicks"), Boolean.TRUE.equals(m.get("vsChampion")));
	}

	private static int i(Map<?, ?> m, String k) {
		Object o = m == null ? null : m.get(k);
		return o instanceof Number ? (int) Math.round(((Number) o).doubleValue()) : 0;
	}
}
