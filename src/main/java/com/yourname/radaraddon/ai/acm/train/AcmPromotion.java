package com.yourname.radaraddon.ai.acm.train;

import com.yourname.radaraddon.ai.acm.AcmGenome;
import com.yourname.radaraddon.ai.acm.AcmTier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Paired, held-out head-to-head gate. Training scores NEVER decide production promotion. */
public final class AcmPromotion {
    public static final int ROUNDS = 12; // two seeds x both sides x 1v1/2v2/3v3
    public final AcmGenome challenger;
    public final AcmGenome incumbent;
    public final int generation;
    private final long seed;
    private final int fixedSide;
    private int index;
    private int attempt;
    private boolean rejected;
    private final List<Double> deltas = new ArrayList<>();

    public AcmPromotion(AcmGenome challenger, AcmGenome incumbent, int generation, long seed, int fixedSide) {
        this.challenger = challenger;
        this.incumbent = incumbent;
        this.generation = generation;
        this.seed = seed;
        this.fixedSide = fixedSide;
    }
    public boolean active() { return !rejected && index < ROUNDS; }
    public int index() { return index; }
    public AcmTrainPlan plan() {
        if (!active()) return null;
        boolean blue = index % 2 == 0;
        int side = fixedSide == 0 ? index / 4 + 1 : fixedSide;
        // Same seed within each swapped pair; no generation/candidate contribution.
        long scenario = seed ^ (0x51A7E000L + (index / 2) * 1009L);
        return new AcmTrainPlan(generation, -2, index, attempt, scenario,
                blue ? challenger : incumbent, true, blue ? incumbent : challenger,
                side, false, null, null, true, blue);
    }
    public void accept(AcmTrainPlan p, boolean aborted, AcmRoundResult blue, AcmRoundResult red) {
        AcmTrainPlan expected = plan();
        if (expected == null || p == null || !p.validation || p.generation != generation
                || p.round != index || p.attempt != attempt || p.seed != expected.seed) return;
        if (aborted || blue == null || red == null) {
            if (++attempt > AcmTrainState.MAX_RETRIES) rejected = true;
            return;
        }
        double delta = score(blue) - score(red);
        deltas.add(p.candidateOnBlue ? delta : -delta);
        index++;
        attempt = 0;
        // A completed mode already regressed: remaining games cannot make this gate pass.
        if (index % 4 == 0) {
            double mode = 0;
            for (int i = index - 4; i < index; i++) mode += deltas.get(i);
            if (!Double.isFinite(mode) || mode / 4 < -0.25) rejected = true;
        }
    }
    private static double score(AcmRoundResult r) {
        List<AcmRoundResult> one = new ArrayList<>();
        one.add(r);
        // Executing a card is exploration, not evidence of combat skill.
        return AcmFitness.score(one) - AcmFitness.tryTerm(r);
    }
    public double meanDelta() {
        double sum = 0;
        for (double d : deltas) sum += d;
        return deltas.isEmpty() ? 0 : sum / deltas.size();
    }
    public boolean passed() {
        if (rejected || index != ROUNDS || deltas.size() != ROUNDS || meanDelta() < AcmTrainState.PROGRESS_DELTA) return false;
        int wins = 0;
        for (int i = 0; i < ROUNDS; i += 2) if (deltas.get(i) + deltas.get(i + 1) > 0) wins++;
        if (wins < 4) return false;
        for (int i = 0; i < ROUNDS; i += 4) {
            double sum = 0;
            for (int j = i; j < i + 4; j++) sum += deltas.get(j);
            if (!Double.isFinite(sum) || sum / 4 < -0.25) return false;
        }
        return true;
    }
    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("challenger", challenger.toMap()); m.put("incumbent", incumbent.toMap());
        m.put("generation", generation); m.put("seed", seed); m.put("fixedSide", fixedSide);
        m.put("index", index); m.put("attempt", attempt); m.put("rejected", rejected);
        m.put("deltas", new ArrayList<Double>(deltas));
        m.put("passed", passed()); m.put("meanDelta", meanDelta());
        return m;
    }
    public static AcmPromotion fromMap(Map<?, ?> m) {
        AcmPromotion p = new AcmPromotion(
            AcmGenome.fromMap((Map<?, ?>) m.get("challenger"), AcmTier.MIXED, "challenger"),
            AcmGenome.fromMap((Map<?, ?>) m.get("incumbent"), AcmTier.MIXED, "incumbent"),
            ((Number)m.get("generation")).intValue(), ((Number)m.get("seed")).longValue(),
            ((Number)m.get("fixedSide")).intValue());
        p.index = ((Number)m.get("index")).intValue(); p.attempt = ((Number)m.get("attempt")).intValue();
        p.rejected = Boolean.TRUE.equals(m.get("rejected"));
        for (Object d : (List<?>)m.get("deltas")) p.deltas.add(((Number)d).doubleValue());
        if (p.index < 0 || p.index > ROUNDS || p.deltas.size() != p.index) throw new IllegalArgumentException("validation progress");
        return p;
    }
}
