package com.yourname.radaraddon.ai.acm.train;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One valid (non-ABORT) training round seen from one physical side (training selects the candidate side). Numbers come from the bench
 * tallies (BenchTally kills/losses, BenchAcmTally AAM / inbound / engagement / gunHits) or, offline,
 * from the duel simulator (gunHits stay 0). Immutable, pure, top-level.
 */
public final class AcmRoundResult {
	public final int perSide;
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
	/** FIGHT tick of the first enemy loss; -1 if none / unknown. */
	public final int firstKillTick;
	/** Enemy AAMs launched this round (redAamLaunched). */
	public final int enemyLaunched;
	/** Enemy loaded AAM racks at FIGHT start; 0 if unknown. */
	public final int enemyAmmo;
	/** Candidate-side ticks in High Yo-Yo / lag / scissors (0 if unknown / old JSON). */
	public final int yoyoTicks;
	public final int lagTicks;
	public final int scissorsTicks;
	/** Own gun damage events on an enemy bench ship (0 if unknown / old JSON / offline). */
	public final int gunHits;
	/** Enemy craft that at least two friendlies damaged (team assist). 0 if unknown / old JSON. */
	public final int coopKills;

	public AcmRoundResult(int kills, int losses, int launched, int hits, int inbound, int survived,
			int engagementTicks, int fightTicks, boolean vsChampion) {
		this(kills, losses, launched, hits, inbound, survived, engagementTicks, fightTicks, vsChampion, -1, 0, 0);
	}

	public AcmRoundResult(int kills, int losses, int launched, int hits, int inbound, int survived,
			int engagementTicks, int fightTicks, boolean vsChampion, int firstKillTick, int enemyLaunched,
			int enemyAmmo) {
		this(kills, losses, launched, hits, inbound, survived, engagementTicks, fightTicks, vsChampion, firstKillTick,
				enemyLaunched, enemyAmmo, 0, 0, 0);
	}

	public AcmRoundResult(int kills, int losses, int launched, int hits, int inbound, int survived,
			int engagementTicks, int fightTicks, boolean vsChampion, int firstKillTick, int enemyLaunched,
			int enemyAmmo, int yoyoTicks, int lagTicks, int scissorsTicks) {
		this(kills, losses, launched, hits, inbound, survived, engagementTicks, fightTicks, vsChampion, firstKillTick,
				enemyLaunched, enemyAmmo, yoyoTicks, lagTicks, scissorsTicks, 0);
	}

	public AcmRoundResult(int kills, int losses, int launched, int hits, int inbound, int survived,
			int engagementTicks, int fightTicks, boolean vsChampion, int firstKillTick, int enemyLaunched,
			int enemyAmmo, int yoyoTicks, int lagTicks, int scissorsTicks, int gunHits) {
		this(kills, losses, launched, hits, inbound, survived, engagementTicks, fightTicks, vsChampion, firstKillTick,
				enemyLaunched, enemyAmmo, yoyoTicks, lagTicks, scissorsTicks, gunHits, 0);
	}

	public AcmRoundResult(int kills, int losses, int launched, int hits, int inbound, int survived,
			int engagementTicks, int fightTicks, boolean vsChampion, int firstKillTick, int enemyLaunched,
			int enemyAmmo, int yoyoTicks, int lagTicks, int scissorsTicks, int gunHits, int coopKills) {
        this(kills, losses, launched, hits, inbound, survived, engagementTicks, fightTicks, vsChampion,
                firstKillTick, enemyLaunched, enemyAmmo, yoyoTicks, lagTicks, scissorsTicks, gunHits, coopKills, 1);
    }

    public AcmRoundResult(int kills, int losses, int launched, int hits, int inbound, int survived,
            int engagementTicks, int fightTicks, boolean vsChampion, int firstKillTick, int enemyLaunched,
            int enemyAmmo, int yoyoTicks, int lagTicks, int scissorsTicks, int gunHits, int coopKills, int perSide) {
        this.perSide = Math.max(1, Math.min(3, perSide));
		this.kills = Math.max(0, kills);
		this.losses = Math.max(0, losses);
		this.launched = Math.max(0, launched);
		this.hits = Math.max(0, Math.min(hits, Math.max(0, launched)));
		this.inbound = Math.max(0, inbound);
		this.survived = Math.max(0, Math.min(survived, Math.max(0, inbound)));
		this.engagementTicks = Math.max(0, engagementTicks);
		this.fightTicks = Math.max(0, fightTicks);
		this.vsChampion = vsChampion;
		this.firstKillTick = firstKillTick < 0 ? -1 : firstKillTick;
		this.enemyLaunched = Math.max(0, enemyLaunched);
		this.enemyAmmo = Math.max(0, enemyAmmo);
		this.yoyoTicks = Math.max(0, yoyoTicks);
		this.lagTicks = Math.max(0, lagTicks);
		this.scissorsTicks = Math.max(0, scissorsTicks);
		this.gunHits = Math.max(0, gunHits);
		this.coopKills = Math.max(0, coopKills);
	}

	/** Never fought at all: no shot, no kill, never inside engagement range, no gun hit. */
	public boolean neverEngaged() {
		return launched == 0 && kills == 0 && engagementTicks == 0 && gunHits == 0;
	}

	public Map<String, Object> toMap() {
		Map<String, Object> m = new LinkedHashMap<String, Object>();
		m.put("perSide", Integer.valueOf(perSide));
		m.put("kills", Integer.valueOf(kills));
		m.put("losses", Integer.valueOf(losses));
		m.put("launched", Integer.valueOf(launched));
		m.put("hits", Integer.valueOf(hits));
		m.put("inbound", Integer.valueOf(inbound));
		m.put("survived", Integer.valueOf(survived));
		m.put("engagementTicks", Integer.valueOf(engagementTicks));
		m.put("fightTicks", Integer.valueOf(fightTicks));
		m.put("vsChampion", Boolean.valueOf(vsChampion));
		m.put("firstKillTick", Integer.valueOf(firstKillTick));
		m.put("enemyLaunched", Integer.valueOf(enemyLaunched));
		m.put("enemyAmmo", Integer.valueOf(enemyAmmo));
		m.put("yoyoTicks", Integer.valueOf(yoyoTicks));
		m.put("lagTicks", Integer.valueOf(lagTicks));
		m.put("scissorsTicks", Integer.valueOf(scissorsTicks));
		m.put("gunHits", Integer.valueOf(gunHits));
		m.put("coopKills", Integer.valueOf(coopKills));
		return m;
	}

	public static AcmRoundResult fromMap(Map<?, ?> m) {
		return new AcmRoundResult(i(m, "kills"), i(m, "losses"), i(m, "launched"), i(m, "hits"), i(m, "inbound"),
				i(m, "survived"), i(m, "engagementTicks"), i(m, "fightTicks"), Boolean.TRUE.equals(m.get("vsChampion")),
				has(m, "firstKillTick") ? i(m, "firstKillTick") : -1, i(m, "enemyLaunched"), i(m, "enemyAmmo"),
				i(m, "yoyoTicks"), i(m, "lagTicks"), i(m, "scissorsTicks"), i(m, "gunHits"), i(m, "coopKills"), has(m, "perSide") ? i(m, "perSide") : 1);
	}

	private static boolean has(Map<?, ?> m, String k) {
		return m != null && m.get(k) instanceof Number;
	}

	private static int i(Map<?, ?> m, String k) {
		Object o = m == null ? null : m.get(k);
		return o instanceof Number ? (int) Math.round(((Number) o).doubleValue()) : 0;
	}
}
