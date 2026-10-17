package com.yourname.radaraddon.ai.acm.train;

import com.yourname.radaraddon.ai.acm.AcmGenome;

/**
 * The next training round: candidate (BLUE, ACM on, its genome) vs either the previous champion (RED, ACM on,
 * champion genome) or the legacy brain (RED, ACM off, no genome). Hall meets may put different genomes on each
 * ship ({@link #blueSlots} / {@link #redSlots}). Immutable, pure, top-level.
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
	/** Craft per side this round (1 / 2 / 3). */
	public final int perSide;
	/** Champion-meet extra (does not score the current population candidate). */
	public final boolean hall;
	/** Per-ship genomes when a hall team meet; null = every ship on the side uses the side genome. */
	public final AcmGenome[] blueSlots;
	public final AcmGenome[] redSlots;

	public AcmTrainPlan(int generation, int candidate, int round, int attempt, long seed, AcmGenome candidateGenome,
			boolean vsChampion, AcmGenome opponentGenome) {
		this(generation, candidate, round, attempt, seed, candidateGenome, vsChampion, opponentGenome, 1, false, null,
				null);
	}

	public AcmTrainPlan(int generation, int candidate, int round, int attempt, long seed, AcmGenome candidateGenome,
			boolean vsChampion, AcmGenome opponentGenome, int perSide, boolean hall, AcmGenome[] blueSlots,
			AcmGenome[] redSlots) {
		this.generation = generation;
		this.candidate = candidate;
		this.round = round;
		this.attempt = attempt;
		this.seed = seed;
		this.candidateGenome = candidateGenome;
		this.vsChampion = vsChampion;
		this.opponentGenome = vsChampion ? opponentGenome : null;
		this.perSide = perSide < 1 ? 1 : (perSide > 3 ? 3 : perSide);
		this.hall = hall;
		this.blueSlots = blueSlots;
		this.redSlots = redSlots;
	}

	public AcmTrainPlan withAttempt(int nextAttempt) {
		return new AcmTrainPlan(generation, candidate, round, nextAttempt, seed, candidateGenome, vsChampion,
				opponentGenome, perSide, hall, blueSlots, redSlots);
	}

	public String label() {
		return "g" + generation + " c" + candidate + " r" + round + (attempt > 0 ? " retry" + attempt : "")
				+ " " + AcmTrainModes.label(perSide) + (hall ? " hall" : "")
				+ (vsChampion ? " vs-champion" : " vs-legacy");
	}
}
