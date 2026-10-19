package com.yourname.radaraddon.ai.acm.train;

import com.yourname.radaraddon.ai.acm.AcmGenome;
import com.yourname.radaraddon.ai.acm.AcmJson;
import com.yourname.radaraddon.ai.acm.AcmTier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Resumable ACM training run (pure state machine; the game side only feeds it bench rounds and writes its files).
 *
 * <p>Loop: for each generation, for each candidate c, for each round r: {@link #nextPlan} gives the round
 * (seed shared by every candidate of the generation; each same-seed pair swaps candidate sides; pairs alternate champion / legacy); {@link #onRound} records it. ABORT rounds
 * are not counted: the same round is retried up to {@link #MAX_RETRIES} times, then skipped. After the last
 * candidate the generation is scored ({@link AcmFitness}), the best becomes the champion (next generation's
 * opponent), history / ranking are updated and {@link AcmEvolution#next} breeds the next population with an RNG
 * derived from (seed, generation) - so a resumed run breeds exactly what an uninterrupted one would.
 *
 * <p>Status: running / paused (session ended: server stop, abort streak, arena) / stopped (train stop) / done
 * (only a finite generation count). {@code generations == 0} keeps planning until stop; it never becomes done.
 * Everything needed to resume is in {@link #toJson} (run.json). Pure, top-level.
 */
public final class AcmTrainState {
	public static final int FORMAT = 3;
	public static final int MAX_RETRIES = 2;
	/**
	 * Minimum paired validation score advantage. Raw training scores never authorize publication.
	 */
	public static final double PROGRESS_DELTA = 0.5;
	public static final String RUNNING = "running";
	public static final String PAUSED = "paused";
	public static final String STOPPED = "stopped";
	public static final String DONE = "done";

	public final AcmTrainConfig config;
	private final int[] mask;
	private String status = RUNNING;
	private String why = "";
	private int generation;
	private int candidate;
	private int round;
	private int attempt;
	private int abortedThisGen;
	private int validThisGen;
	private long abortedTotal;
	private long validTotal;
	private List<AcmGenome> population = new ArrayList<AcmGenome>();
	private final List<List<AcmRoundResult>> results = new ArrayList<List<AcmRoundResult>>();
	private AcmGenome champion = AcmGenome.defaults();
	private double championFitness = Double.NaN;
	private int championGeneration = -1;
	/** Paired advantage of last published challenger. NaN = nothing published in this run. */
	private double publishedFitness = Double.NaN;
    private AcmGenome incumbent = AcmGenome.defaults();
    private AcmGenome productionRookie = AcmGenome.defaults();
    private AcmGenome productionVeteran = AcmGenome.defaults();
    private AcmPromotion promotion;
    private boolean publishReady;
    private boolean legacyRun;
    private final List<Map<String, Object>> validationLog = new ArrayList<>();
	private final List<Map<String, Object>> history = new ArrayList<Map<String, Object>>();
	private final List<AcmGenome> ranked = new ArrayList<AcmGenome>();
	private final List<Double> rankedFitness = new ArrayList<Double>();
	/** One entry per completed generation champion (genome + bonus from later meets). */
	private final List<Map<String, Object>> hall = new ArrayList<Map<String, Object>>();
	private final List<Map<String, Object>> hallLog = new ArrayList<Map<String, Object>>();
	private boolean hallActive;
	private int hallMeetId;
	private int hallIndex;
	private int hallAttempt;
	private boolean finishAfterHall;

	private AcmTrainState(AcmTrainConfig config, int[] mask) {
		this.config = config;
		this.mask = mask == null ? AcmEvolution.allFields() : mask.clone();
	}

	/** New run: generation 0 = seed genome (default constants when null) + mutated copies. */
	public static AcmTrainState create(AcmTrainConfig config, AcmGenome seedGenome, int[] mask) {
		config = config.balanced();
		AcmTrainState s = new AcmTrainState(config, mask);
		AcmGenome base = seedGenome == null ? AcmGenome.defaults() : seedGenome;
		s.champion = base;
        s.incumbent = base;
		s.population = AcmEvolution.initial(base, config.population, AcmRng.forGeneration(config.seed, 0), s.mask);
		s.resetResults();
		return s;
	}

	private void resetResults() {
		results.clear();
		for (int i = 0; i < population.size(); i++) results.add(new ArrayList<AcmRoundResult>());
		abortedThisGen = 0;
		validThisGen = 0;
	}

	/** Spawn seed shared by both legs of a pair and all candidates of a generation. */
	public static long roundSeed(long runSeed, int generation, int round) {
		return runSeed + generation * 1000L + round / 2;
	}

	/** Champion pair then legacy pair; four rounds per complete balanced block. */
	public static boolean vsChampion(int candidate, int round) {
		return ((round / 2) & 1) == 0;
	}

	public AcmTrainPlan nextPlan() {
		if (!RUNNING.equals(status)) return null;
		if (promotion != null && promotion.active()) return promotion.plan();
        if (publishReady) return null; // caller must publish or pause, never overwrite an approved proposal
        if (hallActive) return hallPlan();
		if (!config.infinite() && generation >= config.generations) return null;
		AcmGenome cand = population.get(candidate);
		boolean champ = vsChampion(candidate, round);
		long seed = roundSeed(config.seed, generation, round);
		int per = config.modeMix ? AcmTrainModes.pick(seed) : config.perSide;
		boolean blue = (round & 1) == 0;
        AcmGenome opponent = champ ? hallOpponent(true) : null;
        return new AcmTrainPlan(generation, candidate, round, attempt, seed,
                blue ? cand : opponent, champ, blue ? opponent : cand, per,
                false, null, null, false, blue);
	}

	private AcmGenome hallOpponent(boolean vsChamp) {
		if (!vsChamp || hall.isEmpty()) return champion;
		int pick = round / 2 + generation;
		if (pick % 3 != 2) return champion;
		Map<String, Object> e = hall.get(Math.floorMod(pick, hall.size()));
		Object g = e.get("genome");
		if (g instanceof Map) return AcmGenome.fromMap((Map<?, ?>) g, AcmTier.MIXED, "hall-opp");
		return champion;
	}

	private AcmTrainPlan hallPlan() {
		List<AcmTrainPlan> plans = AcmTrainHall.plans(hall, config.seed, hallMeetId);
		if (hallIndex >= plans.size()) {
			finishHall();
			return nextPlan();
		}
		return plans.get(hallIndex).withAttempt(hallAttempt);
	}

	/**
	 * Records the result of {@code plan}. Returns true when this round completed a generation (caller writes the
	 * generation files). A plan that is not the current one (stale) is ignored.
	 */
	public boolean onRound(AcmTrainPlan plan, boolean aborted, AcmRoundResult result) {
		return onRound(plan, aborted, result, null);
	}

	public boolean onRound(AcmTrainPlan plan, boolean aborted, AcmRoundResult result, AcmRoundResult other) {
		if (!RUNNING.equals(status)) return false;
        if (plan != null && plan.validation) {
            if (promotion == null || !promotion.active()) return false;
            promotion.accept(plan, aborted, result, other);
            if (!promotion.active()) {
                validationLog.add(promotion.toMap());
                publishReady = promotion.passed();
                finishIfComplete();
            }
            return false;
        }
        if ((promotion != null && promotion.active()) || publishReady) return false;
        if (plan != null && plan.hall) return onHallRound(plan, aborted, result, other);
		if (plan == null || plan.generation != generation || plan.candidate != candidate || plan.round != round || plan.attempt != attempt) {
			return false;
		}
		if (!config.infinite() && generation >= config.generations) return false;
		if (aborted || result == null) {
			abortedThisGen++;
			abortedTotal++;
			attempt++;
			if (attempt <= MAX_RETRIES) return false;
		} else {
			results.get(candidate).add(result);
			validThisGen++;
			validTotal++;
		}
		return advance();
	}

	private boolean advance() {
		attempt = 0;
		round++;
		if (round < config.roundsPerCandidate) return false;
		round = 0;
		candidate++;
		if (candidate < population.size()) return false;
		completeGeneration();
		return true;
	}

	private void completeGeneration() {
		int n = population.size();
		double[] f = new double[n];
		double sum = 0.0;
		for (int i = 0; i < n; i++) {
			f[i] = results.get(i).size() == config.roundsPerCandidate ? AcmFitness.score(results.get(i)) : AcmFitness.NO_DATA;
			sum += f[i];
		}
		int[] ord = AcmEvolution.order(f);
		AcmGenome best = population.get(ord[0]);
		champion = best.withTier(AcmTier.MIXED, "champion-g" + generation);
		championFitness = f[ord[0]];
		championGeneration = generation;
        promotion = championFitness > AcmFitness.NO_DATA + 0.5 && !champion.sameValues(incumbent)
                ? new AcmPromotion(champion, incumbent, generation, promotionSeed(), config.modeMix ? 0 : config.perSide) : null;
		ranked.clear();
		rankedFitness.clear();
		for (int i : ord) {
			ranked.add(population.get(i));
			rankedFitness.add(Double.valueOf(f[i]));
		}
		Map<String, Object> h = new LinkedHashMap<String, Object>();
		h.put("gen", Integer.valueOf(generation));
		h.put("best", Double.valueOf(f[ord[0]]));
		h.put("mean", Double.valueOf(sum / n));
		h.put("valid", Integer.valueOf(validThisGen));
		h.put("aborted", Integer.valueOf(abortedThisGen));
		h.put("champion", champion.toMap());
		history.add(h);
		int next = generation + 1;
		if (config.infinite() || next < config.generations) {
			population = AcmEvolution.next(population, f, next, AcmRng.forGeneration(config.seed, next), mask);
		}
		generation = next;
		candidate = 0;
		round = 0;
		attempt = 0;
		resetResults();
		appendHall(best.withTier(AcmTier.MIXED, "champion-g" + (generation - 1)), f[ord[0]], generation - 1);
		if (AcmTrainHall.due(history.size())) startHall();
        finishIfComplete();
	}

	private void appendHall(AcmGenome g, double fitness, int gen) {
		Map<String, Object> e = new LinkedHashMap<String, Object>();
		e.put("gen", Integer.valueOf(gen));
		e.put("fitness", Double.valueOf(fitness));
		e.put("genome", g.toMap());
		e.put("bonus", Double.valueOf(0.0));
		hall.add(e);
	}

	private void startHall() {
		hallMeetId = history.size();
		hallIndex = 0;
		hallAttempt = 0;
		hallActive = AcmTrainHall.planCount(hall, config.seed, hallMeetId) > 0;
	}

	private void finishHall() {
		hallActive = false;
		hallIndex = 0;
		hallAttempt = 0;
        finishAfterHall = false;
        finishIfComplete();
	}

	private boolean onHallRound(AcmTrainPlan plan, boolean aborted, AcmRoundResult result, AcmRoundResult other) {
		if (plan == null || !plan.hall || plan.generation != hallMeetId || plan.candidate != hallIndex) return false;
		if (aborted || result == null) {
			hallAttempt++;
			if (hallAttempt <= MAX_RETRIES) return false;
		} else {
			creditHallSide(plan.blueSlots, plan.candidateGenome, result);
			creditHallSide(plan.redSlots, plan.opponentGenome, other);
			Map<String, Object> row = new LinkedHashMap<String, Object>();
			row.put("meet", Integer.valueOf(hallMeetId));
			row.put("pair", Integer.valueOf(hallIndex));
			row.put("mode", AcmTrainModes.label(plan.perSide));
			row.put("blue", result.toMap());
			if (other != null) row.put("red", other.toMap());
			hallLog.add(row);
		}
		hallAttempt = 0;
		hallIndex++;
		if (hallIndex >= AcmTrainHall.planCount(hall, config.seed, hallMeetId)) finishHall();
		return false;
	}

	private void creditHallSide(AcmGenome[] slots, AcmGenome lead, AcmRoundResult result) {
		if (result == null) return;
		if (slots != null && slots.length > 0) {
			for (int i = 0; i < slots.length; i++) creditHall(slots[i], result);
			return;
		}
		creditHall(lead, result);
	}

	private void creditHall(AcmGenome g, AcmRoundResult result) {
		if (g == null || result == null) return;
		List<AcmRoundResult> one = new ArrayList<AcmRoundResult>();
		one.add(result);
		double add = AcmFitness.score(one);
		for (int i = 0; i < hall.size(); i++) {
			Map<String, Object> e = hall.get(i);
			Object raw = e.get("genome");
			if (!(raw instanceof Map)) continue;
			AcmGenome hg = AcmGenome.fromMap((Map<?, ?>) raw, AcmTier.MIXED, "");
			if (!hg.sameValues(g)) continue;
			Object b = e.get("bonus");
			double prev = b instanceof Number ? ((Number) b).doubleValue() : 0.0;
			e.put("bonus", Double.valueOf(prev + add));
			return;
		}
	}

	/**
	 * An approved validation remains pending until the caller successfully writes and installs it.
	 */
    /** Query only: disk failure must not consume approval. */
    public boolean consumeProgress() { return publishReady; }
    public void acknowledgePublication() {
        if (!publishReady || promotion == null || !promotion.passed()) throw new IllegalStateException("unvalidated publication");
        incumbent = promotion.challenger;
        publishedFitness = promotion.meanDelta();
        publishReady = false;
        finishIfComplete();
    }
    private void finishIfComplete() {
        if (!config.infinite() && generation >= config.generations && !hallActive && !publishReady
                && (promotion == null || !promotion.active())) {
            status = DONE;
            why = "all generations and validation evaluated";
        }
    }
    public boolean legacyRun() { return legacyRun; }
    public AcmGenome incumbent() { return incumbent; }
    /** Capture the real production book, including on resume if an operator changed it. */
    public void productionBook(com.yourname.radaraddon.ai.acm.AcmTierBook book) {
        AcmGenome live = book == null ? AcmGenome.defaults() : book.tier(AcmTier.ACE);
        productionRookie = book == null ? AcmGenome.defaults() : book.tier(AcmTier.ROOKIE);
        productionVeteran = book == null ? AcmGenome.defaults() : book.tier(AcmTier.VETERAN);
        if (!live.sameValues(incumbent)) {
            incumbent = live;
            publishReady = false;
            promotion = championGeneration >= 0 && championFitness > AcmFitness.NO_DATA + 0.5
                    && !champion.sameValues(live)
                    ? new AcmPromotion(champion, live, championGeneration, promotionSeed(), config.modeMix ? 0 : config.perSide) : null;
        }
    }
    /**
     * 每次晋升验证换一组留出种子（第 1 次与旧版相同）：长跑里冠军反复对同 6 局会变成对考题选拔。
     * 派生种子存进 AcmPromotion（toMap "seed"），续跑一致，run.json 格式不变。
     */
    private long promotionSeed() {
        int trial = validationLog.size();
        return trial == 0 ? config.seed : config.seed ^ (0x9E3779B97F4A7C15L * trial);
    }
    /** Only the validated ace is promoted. Unvalidated runners-up must never replace other tiers. */
    public String validatedTiers() {
        if (!publishReady || promotion == null || !promotion.passed()) throw new IllegalStateException("validation required");
        return com.yourname.radaraddon.ai.acm.AcmTierBook.toJson(productionRookie, productionVeteran,
                promotion.challenger, "paired validation " + config.runId + " g" + promotion.generation
                + " mean delta " + promotion.meanDelta());
    }

	// ---- control ----

	public void stop(String reason) {
		if (!DONE.equals(status)) {
			status = STOPPED;
			why = reason == null ? "" : reason;
		}
	}

	public void pause(String reason) {
		if (!DONE.equals(status)) {
			status = PAUSED;
			why = reason == null ? "" : reason;
		}
	}

	/** Paused / stopped -&gt; running (continues at the persisted generation / candidate / round). */
	public boolean resume() {
		if (DONE.equals(status)) return false;
		status = RUNNING;
		why = "";
		attempt = 0;
		return true;
	}

	public String status() {
		return status;
	}

	public String why() {
		return why;
	}

	public boolean done() {
		return DONE.equals(status);
	}

	public int generation() {
		return generation;
	}

	public int candidate() {
		return candidate;
	}

	public int round() {
		return round;
	}

	public long validTotal() {
		return validTotal;
	}

	public long abortedTotal() {
		return abortedTotal;
	}

	public AcmGenome champion() {
		return champion;
	}

	public double championFitness() {
		return championFitness;
	}

	public int championGeneration() {
		return championGeneration;
	}

	public double publishedFitness() {
		return publishedFitness;
	}

	public List<AcmGenome> population() {
		return new ArrayList<AcmGenome>(population);
	}

	public List<Map<String, Object>> history() {
		return history;
	}

	/** Best-first genomes of the last completed generation. */
	public List<AcmGenome> ranked() {
		return new ArrayList<AcmGenome>(ranked);
	}

	public boolean hallActive() {
		return hallActive;
	}

	public int hallSize() {
		return hall.size();
	}

	public List<Map<String, Object>> hall() {
		return new ArrayList<Map<String, Object>>(hall);
	}

	public List<Double> rankedFitness() {
		return new ArrayList<Double>(rankedFitness);
	}

	/**
	 * Best {@code k} distinct genomes for export: last generation's ranking first, then earlier champions
	 * (newest first) to fill; the default genome as last resort.
	 */
	public List<AcmGenome> best(int k) {
		List<AcmGenome> out = new ArrayList<AcmGenome>();
		for (AcmGenome g : ranked) addDistinct(out, g, k);
		for (int i = history.size() - 1; i >= 0 && out.size() < k; i--) {
			Object c = history.get(i).get("champion");
			if (c instanceof Map) addDistinct(out, AcmGenome.fromMap((Map<?, ?>) c, AcmTier.MIXED, "champion"), k);
		}
		addDistinct(out, AcmGenome.defaults(), k);
		return out;
	}

	private static void addDistinct(List<AcmGenome> out, AcmGenome g, int k) {
		if (g == null || out.size() >= k) return;
		for (AcmGenome o : out) {
			if (o.sameValues(g)) return;
		}
		out.add(g);
	}

	/** tiers.json for the best three: ace = best, veteran = 2nd, rookie = 3rd. */
	public String exportTiers() {
		List<AcmGenome> b = best(3);
		AcmGenome ace = b.get(0);
		AcmGenome vet = b.size() > 1 ? b.get(1) : ace;
		AcmGenome rook = b.size() > 2 ? b.get(2) : vet;
		return com.yourname.radaraddon.ai.acm.AcmTierBook.toJson(rook, vet, ace,
				"acm-train snapshot " + config.runId + " gen " + Math.max(0, championGeneration) + " (" + config.blueUnit
						+ " vs " + config.redUnit + " " + config.mode() + ", not a final book)");
	}

	public String describe() {
		StringBuilder b = new StringBuilder();
		b.append("run ").append(config.runId).append(' ').append(status);
		if (!why.isEmpty()) b.append(" (").append(why).append(')');
		if (config.infinite()) {
			b.append(String.format(Locale.ROOT, " gen %d cand %d/%d round %d/%d valid %d aborted %d",
					generation + 1, candidate + 1, config.population, round + 1, config.roundsPerCandidate,
					validTotal, abortedTotal));
		} else {
			b.append(String.format(Locale.ROOT, " gen %d/%d cand %d/%d round %d/%d valid %d aborted %d",
					Math.min(generation + 1, config.generations), config.generations, candidate + 1, config.population,
					round + 1, config.roundsPerCandidate, validTotal, abortedTotal));
		}
		if (championGeneration >= 0) {
			b.append(String.format(Locale.ROOT, " generation-winner g%d fitness %.2f", championGeneration, championFitness));
		}
		if (promotion != null && promotion.active()) b.append(" validation ").append(promotion.index()).append("/12");
        if (publishReady) b.append(" validated-awaiting-publication");
        else if (promotion != null && !promotion.active() && !promotion.passed())
            b.append(" validation-rejected ").append(promotion.index()).append("/12");
        b.append(Double.isNaN(publishedFitness) ? " published=none" : " published=validated");
        if (hallActive) {
			b.append(String.format(Locale.ROOT, " hall %d/%d", hallIndex + 1,
					Math.max(1, AcmTrainHall.planCount(hall, config.seed, hallMeetId))));
		}
		b.append(" | ").append(config.blueUnit).append(" vs ").append(config.redUnit).append(' ').append(config.mode())
				.append(" pop ").append(config.population).append(" seed ").append(config.seed);
		return b.toString();
	}

	// ---- files ----

	public static String csvHeader() {
		StringBuilder b = new StringBuilder("gen,best,mean,validRounds,abortedRounds");
		for (String n : AcmGenome.NAMES) b.append(',').append(n);
		return b.toString();
	}

	/** generations.csv: header + one row per completed generation (champion genome fields). */
	public String generationCsv() {
		StringBuilder b = new StringBuilder(csvHeader()).append('\n');
		for (Map<String, Object> h : history) {
			b.append(n(h.get("gen"))).append(',').append(n(h.get("best"))).append(',').append(n(h.get("mean")))
					.append(',').append(n(h.get("valid"))).append(',').append(n(h.get("aborted")));
			Object c = h.get("champion");
			AcmGenome g = c instanceof Map ? AcmGenome.fromMap((Map<?, ?>) c, AcmTier.MIXED, "") : AcmGenome.defaults();
			for (int i = 0; i < AcmGenome.COUNT; i++) b.append(',').append(AcmJson.num(g.get(i)));
			b.append('\n');
		}
		return b.toString();
	}

	public String championsJson() {
		Map<String, Object> m = new LinkedHashMap<String, Object>();
		m.put("runId", config.runId);
		List<Object> list = new ArrayList<Object>();
		for (Map<String, Object> h : history) {
			Map<String, Object> e = new LinkedHashMap<String, Object>();
			e.put("gen", h.get("gen"));
			e.put("fitness", h.get("best"));
			e.put("genome", h.get("champion"));
			list.add(e);
		}
		m.put("champions", list);
		List<Object> top = new ArrayList<Object>();
		for (int i = 0; i < ranked.size(); i++) {
			Map<String, Object> e = new LinkedHashMap<String, Object>();
			e.put("rank", Integer.valueOf(i + 1));
			e.put("fitness", rankedFitness.get(i));
			e.put("genome", ranked.get(i).toMap());
			top.add(e);
		}
		m.put("lastGenerationRanking", top);
		m.put("hall", new ArrayList<Object>(hall));
		m.put("hallLog", new ArrayList<Object>(hallLog));
        m.put("validationLog", new ArrayList<Object>(validationLog));
		return AcmJson.write(m) + "\n";
	}

	public String toJson() {
		Map<String, Object> m = new LinkedHashMap<String, Object>();
		m.put("format", Integer.valueOf(legacyRun ? 1 : FORMAT));
        m.put("incumbent", incumbent.toMap());
        m.put("productionRookie", productionRookie.toMap());
        m.put("productionVeteran", productionVeteran.toMap());
        m.put("promotion", promotion == null ? null : promotion.toMap());
        m.put("publishReady", publishReady);
		m.put("config", config.toMap());
		m.put("status", status);
		m.put("why", why);
		m.put("generation", Integer.valueOf(generation));
		m.put("candidate", Integer.valueOf(candidate));
		m.put("round", Integer.valueOf(round));
		m.put("attempt", Integer.valueOf(attempt));
		m.put("abortedThisGen", Integer.valueOf(abortedThisGen));
		m.put("validThisGen", Integer.valueOf(validThisGen));
		m.put("abortedTotal", Long.valueOf(abortedTotal));
		m.put("validTotal", Long.valueOf(validTotal));
		List<Object> maskList = new ArrayList<Object>();
		for (int i : mask) maskList.add(Integer.valueOf(i));
		m.put("mask", maskList);
		m.put("champion", champion.toMap());
		m.put("championFitness", Double.isNaN(championFitness) ? null : Double.valueOf(championFitness));
		m.put("championGeneration", Integer.valueOf(championGeneration));
		m.put("publishedFitness", Double.isNaN(publishedFitness) ? null : Double.valueOf(publishedFitness));
		List<Object> pop = new ArrayList<Object>();
		for (AcmGenome g : population) pop.add(g.toMap());
		m.put("population", pop);
		List<Object> res = new ArrayList<Object>();
		for (List<AcmRoundResult> rs : results) {
			List<Object> one = new ArrayList<Object>();
			for (AcmRoundResult r : rs) one.add(r.toMap());
			res.add(one);
		}
		m.put("results", res);
		m.put("history", new ArrayList<Object>(history));
		List<Object> rk = new ArrayList<Object>();
		for (int i = 0; i < ranked.size(); i++) {
			Map<String, Object> e = new LinkedHashMap<String, Object>();
			e.put("fitness", rankedFitness.get(i));
			e.put("genome", ranked.get(i).toMap());
			rk.add(e);
		}
		m.put("ranked", rk);
		m.put("hall", new ArrayList<Object>(hall));
		m.put("hallLog", new ArrayList<Object>(hallLog));
        m.put("validationLog", new ArrayList<Object>(validationLog));
		m.put("hallActive", Boolean.valueOf(hallActive));
		m.put("hallMeetId", Integer.valueOf(hallMeetId));
		m.put("hallIndex", Integer.valueOf(hallIndex));
		m.put("hallAttempt", Integer.valueOf(hallAttempt));
		m.put("finishAfterHall", Boolean.valueOf(finishAfterHall));
		return AcmJson.write(m) + "\n";
	}

	public static AcmTrainState fromJson(String json) {
		Object root = AcmJson.parse(json);
		if (!(root instanceof Map)) throw new IllegalArgumentException("run.json root");
		Map<?, ?> m = (Map<?, ?>) root;
		Object cfg = m.get("config");
		if (!(cfg instanceof Map)) throw new IllegalArgumentException("run.json config");
		int[] mask = null;
		Object mk = m.get("mask");
		if (mk instanceof List) {
			List<?> l = (List<?>) mk;
			mask = new int[l.size()];
			for (int i = 0; i < mask.length; i++) mask[i] = (int) Math.round(((Number) l.get(i)).doubleValue());
		}
		AcmTrainState s = new AcmTrainState(AcmTrainConfig.fromMap((Map<?, ?>) cfg), mask);
		s.legacyRun = num(m.get("format")) != FORMAT;
        if (m.get("incumbent") instanceof Map) s.incumbent = AcmGenome.fromMap((Map<?, ?>)m.get("incumbent"), AcmTier.ACE, "incumbent");
        if (m.get("productionRookie") instanceof Map) s.productionRookie = AcmGenome.fromMap((Map<?, ?>)m.get("productionRookie"), AcmTier.ROOKIE, "rookie");
        if (m.get("productionVeteran") instanceof Map) s.productionVeteran = AcmGenome.fromMap((Map<?, ?>)m.get("productionVeteran"), AcmTier.VETERAN, "veteran");
        if (m.get("promotion") instanceof Map) s.promotion = AcmPromotion.fromMap((Map<?, ?>)m.get("promotion"));
        s.publishReady = Boolean.TRUE.equals(m.get("publishReady")) && s.promotion != null && s.promotion.passed();
        copyMapList(m.get("validationLog"), s.validationLog);
		s.status = str(m.get("status"), RUNNING);
		s.why = str(m.get("why"), "");
		s.generation = num(m.get("generation"));
		s.candidate = num(m.get("candidate"));
		s.round = num(m.get("round"));
		s.attempt = num(m.get("attempt"));
		s.abortedThisGen = num(m.get("abortedThisGen"));
		s.validThisGen = num(m.get("validThisGen"));
		s.abortedTotal = num(m.get("abortedTotal"));
		s.validTotal = num(m.get("validTotal"));
		Object ch = m.get("champion");
		s.champion = ch instanceof Map ? AcmGenome.fromMap((Map<?, ?>) ch, AcmTier.MIXED, "champion") : AcmGenome.defaults();
		Object cf = m.get("championFitness");
		s.championFitness = cf instanceof Number ? ((Number) cf).doubleValue() : Double.NaN;
		s.championGeneration = m.get("championGeneration") instanceof Number ? num(m.get("championGeneration")) : -1;
		Object pf = m.get("publishedFitness");
		s.publishedFitness = pf instanceof Number ? ((Number) pf).doubleValue() : Double.NaN;
		s.population = new ArrayList<AcmGenome>();
		Object pop = m.get("population");
		if (pop instanceof List) {
			int i = 0;
			for (Object o : (List<?>) pop) {
				if (o instanceof Map) s.population.add(AcmGenome.fromMap((Map<?, ?>) o, AcmTier.MIXED, "g" + s.generation + "c" + i));
				i++;
			}
		}
		if (s.population.size() != s.config.population && !s.done()) {
			throw new IllegalArgumentException("run.json population size " + s.population.size() + " != " + s.config.population);
		}
		s.results.clear();
		Object res = m.get("results");
		for (int i = 0; i < s.population.size(); i++) s.results.add(new ArrayList<AcmRoundResult>());
		if (res instanceof List) {
			List<?> l = (List<?>) res;
			for (int i = 0; i < l.size() && i < s.results.size(); i++) {
				if (!(l.get(i) instanceof List)) continue;
				for (Object o : (List<?>) l.get(i)) {
					if (o instanceof Map) s.results.get(i).add(AcmRoundResult.fromMap((Map<?, ?>) o));
				}
			}
		}
		Object hist = m.get("history");
		if (hist instanceof List) {
			for (Object o : (List<?>) hist) {
				if (!(o instanceof Map)) continue;
				Map<String, Object> h = new LinkedHashMap<String, Object>();
				for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) h.put(String.valueOf(e.getKey()), e.getValue());
				s.history.add(h);
			}
		}
		Object rk = m.get("ranked");
		if (rk instanceof List) {
			for (Object o : (List<?>) rk) {
				if (!(o instanceof Map)) continue;
				Map<?, ?> e = (Map<?, ?>) o;
				Object g = e.get("genome");
				if (!(g instanceof Map)) continue;
				s.ranked.add(AcmGenome.fromMap((Map<?, ?>) g, AcmTier.MIXED, "ranked"));
				Object f = e.get("fitness");
				s.rankedFitness.add(Double.valueOf(f instanceof Number ? ((Number) f).doubleValue() : Double.NaN));
			}
		}
		copyMapList(m.get("hall"), s.hall);
		copyMapList(m.get("hallLog"), s.hallLog);
		s.hallActive = Boolean.TRUE.equals(m.get("hallActive"));
		s.hallMeetId = m.get("hallMeetId") instanceof Number ? num(m.get("hallMeetId")) : 0;
		s.hallIndex = m.get("hallIndex") instanceof Number ? num(m.get("hallIndex")) : 0;
		s.hallAttempt = m.get("hallAttempt") instanceof Number ? num(m.get("hallAttempt")) : 0;
		s.finishAfterHall = Boolean.TRUE.equals(m.get("finishAfterHall"));
		return s;
	}

	private static void copyMapList(Object raw, List<Map<String, Object>> dest) {
		if (!(raw instanceof List)) return;
		for (Object o : (List<?>) raw) {
			if (!(o instanceof Map)) continue;
			Map<String, Object> h = new LinkedHashMap<String, Object>();
			for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) h.put(String.valueOf(e.getKey()), e.getValue());
			dest.add(h);
		}
	}

	/** History values come back from run.json as Double: print integers without ".0". */
	private static String n(Object o) {
		return o instanceof Number ? AcmJson.num(((Number) o).doubleValue()) : "";
	}

	private static String str(Object o, String d) {
		return o == null ? d : o.toString();
	}

	private static int num(Object o) {
		return o instanceof Number ? (int) Math.round(((Number) o).doubleValue()) : 0;
	}
}
