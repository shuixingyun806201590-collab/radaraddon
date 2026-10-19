package com.yourname.radaraddon.ai.acm.train;

import com.yourname.radaraddon.ai.acm.AcmGenome;

/**
 * The next training round: candidate swaps physical sides within same-seed pairs against either
 * the champion (ACM on) or the legacy brain (ACM off). Hall meets may put different genomes on each
 * ship ({@link #blueSlots} / {@link #redSlots}). Immutable, pure, top-level.
 */
public final class AcmTrainPlan {
	public final boolean validation;
	public final boolean candidateOnBlue;
	public final int generation;
	public final int candidate;
	public final int round;
	public final int attempt;
	public final long seed;
	/** Physical BLUE genome (historical field name); use candidateOnBlue for candidate scoring. */
	public final AcmGenome candidateGenome;
	public final boolean vsChampion;
	/** Physical RED genome; null only when that physical side uses the legacy brain. */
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
        this(generation, candidate, round, attempt, seed, candidateGenome, vsChampion, opponentGenome,
                perSide, hall, blueSlots, redSlots, false, true);
    }

    public AcmTrainPlan(int generation, int candidate, int round, int attempt, long seed, AcmGenome candidateGenome,
            boolean vsChampion, AcmGenome opponentGenome, int perSide, boolean hall, AcmGenome[] blueSlots,
            AcmGenome[] redSlots, boolean validation, boolean candidateOnBlue) {
        this.validation = validation;
        this.candidateOnBlue = candidateOnBlue;
		this.generation = generation;
		this.candidate = candidate;
		this.round = round;
		this.attempt = attempt;
		this.seed = seed;
		this.candidateGenome = candidateGenome;
		this.vsChampion = vsChampion;
		this.opponentGenome = opponentGenome;
		this.perSide = perSide < 1 ? 1 : (perSide > 3 ? 3 : perSide);
		this.hall = hall;
		this.blueSlots = blueSlots;
		this.redSlots = redSlots;
	}

	public AcmTrainPlan withAttempt(int nextAttempt) {
		return new AcmTrainPlan(generation, candidate, round, nextAttempt, seed, candidateGenome, vsChampion,
				opponentGenome, perSide, hall, blueSlots, redSlots, validation, candidateOnBlue);
	}

    public boolean blueAcm() { return validation || hall || candidateOnBlue || vsChampion; }
    public boolean redAcm() { return validation || hall || !candidateOnBlue || vsChampion; }

	public String label() {
		return "g" + generation + " c" + candidate + " r" + round + (attempt > 0 ? " retry" + attempt : "")
				+ (validation ? " validation" : "") + " " + AcmTrainModes.label(perSide) + (hall ? " hall" : "")
				+ (vsChampion ? " vs-champion" : " vs-legacy") + (candidateOnBlue ? " candidate=blue" : " candidate=red");
	}
}
