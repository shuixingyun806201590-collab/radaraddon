package com.yourname.radaraddon.deadlystrike.learn;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One sortie. A reset opens a different episode; this one does not lend its shots forward. */
public final class DsLearnEpisode {

	private static final java.util.concurrent.atomic.AtomicLong NEXT_ID = new java.util.concurrent.atomic.AtomicLong(1L);

	public final long id;
	public final long shipId;
	public final int generation;
	final List<DsLearnTransition> rows = new ArrayList<>();
	final List<DsDecisionEvidence> audit = new ArrayList<>();
	public int auditDrops;
	final Map<Long, DsLearnTransition> byShot = new HashMap<>();
	final Map<Long, DsLearnObs> droppedObs = new HashMap<>();
	final Map<Long, DsLearnKind> dropped = new HashMap<>();
	final Map<Long, DsLearnKind> outcomes = new HashMap<>();
    final Map<Long, Long> shotTicks = new HashMap<>();
    final Map<Long, DsLearnContract> contracts = new LinkedHashMap<>();
    final Map<Long, DsShotEffect> effects = new LinkedHashMap<>();
    public int effectDrops;
    Object world;
    long lastTick = -1L;
    long pendingReserve;
	public boolean sealed;
	public boolean frozen;
	public boolean truncated;
	public boolean rtb;
	public boolean unload;
	public int drops;
	public int late;
	public long sealTick = -1L;
	public long settleUntil = -1L;
	public double damageCredit;
	public int kills;
	public double truth = Double.NaN;
	private long decisions;

	private DsLearnEpisode(long id, long shipId, int generation) {
		this.id = id;
		this.shipId = shipId;
		this.generation = generation;
	}

	static DsLearnEpisode open(long shipId, int generation) {
		return new DsLearnEpisode(NEXT_ID.getAndIncrement(), shipId, generation);
	}

	static DsLearnEpisode restore(long id, long shipId, int generation) {
		// Offline snapshots are never registered as live episodes. Untrusted file IDs
		// must not advance (or overflow) the live process allocator.
		return new DsLearnEpisode(id, shipId, generation);
	}

	public DsLearnKind outcome(long shotId) { return outcomes.get(shotId); }
	public java.util.List<DsDecisionEvidence> decisionEvidence() { return java.util.List.copyOf(audit); }
	public DsLearnContract contract(long shotId) { return contracts.get(shotId); }
    public DsShotEffect effect(long shotId) { return effects.get(shotId); }

	public int rows() {
		return rows.size();
	}

	public DsLearnTransition row(int index) {
		return rows.get(index);
	}

	public boolean trainable() {
        return sealed && frozen && !truncated && drops == 0
                && rows.stream().anyMatch(row -> row.obs != null || row.spawned > 0);
	}

	public String actor() {
		StringBuilder out = new StringBuilder();
		out.append("episode=").append(id).append(" gen=").append(generation);
		for (int i = 0; i < rows.size(); i++) {
			DsLearnObs obs = rows.get(i).obs;
			if (obs != null) {
				out.append(" | ").append(obs.actor());
			}
		}
		return out.toString();
	}

	public String critic() {
		return "truth=" + truth;
	}

	boolean room() {
		return !sealed && rows.size() < DsLearnBudget.MAX_EPISODE_ROWS;
	}

	long nextDecision() {
		decisions++;
		return decisions;
	}

	void seal(long tick, boolean freeze) {
		if (!sealed) {
			sealed = true;
			sealTick = tick;
			settleUntil = tick > Long.MAX_VALUE - 40 ? Long.MAX_VALUE : tick + 40L;
		}
		if (freeze) {
			frozen = true;
		}
	}

	boolean accepts(long tick) {
		if (frozen) {
			return false;
		}
		if (!sealed) {
			return true;
		}
		return tick <= settleUntil;
	}
}
