package com.yourname.radaraddon.ai.acm.train;

import com.yourname.radaraddon.ai.acm.AcmGenome;

/**
 * The next training round: candidate (BLUE, ACM on, its genome) vs either the previous champion (RED, ACM on,
 * champion genome) or the legacy brain (RED, ACM off, no genome). Immutable, pure, top-level.
 */
public final class AcmTrainPlan {
	public final int generation;
	public final int candidate;
	public final int round;
	public final int attempt;
	public final long seed;
	public final AcmGenome candidateGenome;
	public final boolean vsChampion;
	/** Opponent genome when {@link #vsChampion}, else null (legacy brain). */
	public final AcmGenome opponentGenome;

	public AcmTrainPlan(int generation, int candidate, int round, int attempt, long seed, AcmGenome candidateGenome,
			boolean vsChampion, AcmGenome opponentGenome) {
		this.generation = generation;
		this.candidate = candidate;
		this.round = round;
		this.attempt = attempt;
		this.seed = seed;
		this.candidateGenome = candidateGenome;
		this.vsChampion = vsChampion;
		this.opponentGenome = vsChampion ? opponentGenome : null;
	}

	public String label() {
		return "g" + generation + " c" + candidate + " r" + round + (attempt > 0 ? " retry" + attempt : "")
				+ (vsChampion ? " vs-champion" : " vs-legacy");
	}
}
