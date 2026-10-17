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
 * (seed shared by every candidate of the generation; opponent alternates champion / legacy by (r + c) parity, so
 * with an even rounds count each candidate sees exactly half of each); {@link #onRound} records it. ABORT rounds
 * are not counted: the same round is retried up to {@link #MAX_RETRIES} times, then skipped. After the last
 * candidate the generation is scored ({@link AcmFitness}), the best becomes the champion (next generation's
 * opponent), history / ranking are updated and {@link AcmEvolution#next} breeds the next population with an RNG
 * derived from (seed, generation) - so a resumed run breeds exactly what an uninterrupted one would.
 *
 * <p>Status: running / paused (session ended: server stop, abort streak, arena) / stopped (train stop) / done.
 * Everything needed to resume is in {@link #toJson} (run.json). Pure, top-level.
 */
public final class AcmTrainState {
	public static final int FORMAT = 1;
	public static final int MAX_RETRIES = 2;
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
	private final List<Map<String, Object>> history = new ArrayList<Map<String, Object>>();
	private final List<AcmGenome> ranked = new ArrayList<AcmGenome>();
	private final List<Double> rankedFitness = new ArrayList<Double>();

	private AcmTrainState(AcmTrainConfig config, int[] mask) {
		this.config = config;
		this.mask = mask == null ? AcmEvolution.allFields() : mask.clone();
	}

	/** New run: generation 0 = seed genome (default constants when null) + mutated copies. */
	public static AcmTrainState create(AcmTrainConfig config, AcmGenome seedGenome, int[] mask) {
		AcmTrainState s = new AcmTrainState(config, mask);
		AcmGenome base = seedGenome == null ? AcmGenome.defaults() : seedGenome;
		s.champion = base;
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

	/** Spawn seed of a round: shared by all candidates of a generation (common random numbers). */
	public static long roundSeed(long runSeed, int generation, int round) {
		return runSeed + generation * 1000L + round;
	}

	/** Champion vs legacy alternation (exactly half each per candidate when rounds is even). */
	public static boolean vsChampion(int candidate, int round) {
		return ((candidate + round) & 1) == 0;
	}

	public AcmTrainPlan nextPlan() {
		if (!RUNNING.equals(status) || generation >= config.generations) return null;
		AcmGenome cand = population.get(candidate);
		boolean champ = vsChampion(candidate, round);
		return new AcmTrainPlan(generation, candidate, round, attempt, roundSeed(config.seed, generation, round), cand,
				champ, champion);
	}

	/**
	 * Records the result of {@code plan}. Returns true when this round completed a generation (caller writes the
	 * generation files). A plan that is not the current one (stale) is ignored.
	 */
	public boolean onRound(AcmTrainPlan plan, boolean aborted, AcmRoundResult result) {
		if (plan == null || plan.generation != generation || plan.candidate != candidate || plan.round != round
				|| generation >= config.generations) {
			return false;
		}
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
			f[i] = AcmFitness.score(results.get(i));
			sum += f[i];
		}
		int[] ord = AcmEvolution.order(f);
		AcmGenome best = population.get(ord[0]);
		champion = best.withTier(AcmTier.MIXED, "champion-g" + generation);
		championFitness = f[ord[0]];
		championGeneration = generation;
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
		if (next < config.generations) {
			population = AcmEvolution.next(population, f, next, AcmRng.forGeneration(config.seed, next), mask);
		}
		generation = next;
		candidate = 0;
		round = 0;
		attempt = 0;
		resetResults();
		if (generation >= config.generations) {
			status = DONE;
			why = "all generations evaluated";
		}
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
				"acm-train " + config.runId + " gen " + Math.max(0, championGeneration) + " (" + config.blueUnit + " vs "
						+ config.redUnit + " " + config.mode() + ")");
	}

	public String describe() {
		StringBuilder b = new StringBuilder();
		b.append("run ").append(config.runId).append(' ').append(status);
		if (!why.isEmpty()) b.append(" (").append(why).append(')');
		b.append(String.format(Locale.ROOT, " gen %d/%d cand %d/%d round %d/%d valid %d aborted %d",
				Math.min(generation + 1, config.generations), config.generations, candidate + 1, config.population,
				round + 1, config.roundsPerCandidate, validTotal, abortedTotal));
		if (championGeneration >= 0) {
			b.append(String.format(Locale.ROOT, " champion g%d fitness %.2f", championGeneration, championFitness));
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
		return AcmJson.write(m) + "\n";
	}

	public String toJson() {
		Map<String, Object> m = new LinkedHashMap<String, Object>();
		m.put("format", Integer.valueOf(FORMAT));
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
		return s;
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
