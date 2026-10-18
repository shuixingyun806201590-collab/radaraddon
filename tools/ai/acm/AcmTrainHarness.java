import com.yourname.radaraddon.ai.acm.*;
import com.yourname.radaraddon.ai.acm.maneuver.*;
import com.yourname.radaraddon.ai.acm.train.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * ACM training checks (tools/ai/test_acm_train.py compiles this against the REAL ai/acm, ai/acm/maneuver and
 * ai/acm/train classes plus the Minecraft stubs of test_acm_a1a2). Prints "ok"/"FAIL" lines and "PASS all".
 */
public final class AcmTrainHarness {
  static int failures = 0;
  static final double S = 20.0;
  static final AcmThreatView NO_THREAT = new AcmThreatView(false, 0, 0, 0, 0, 0, false, false, false);

  static void check(boolean ok, String label, String detail) {
    System.out.println((ok ? "ok   " : "FAIL ") + label + " :: " + detail);
    if (!ok) failures++;
  }

  public static void main(String[] args) throws Exception {
    Path tmp = Path.of(args[0]);
    defaults();
    equivalence();
    bounds();
    fitness();
    opening();
    modes();
    stateMachine();
    hallMeet();
    continuous(tmp);
    resumeAndFiles(tmp);
    evolutionImproves();
    mapping();
    tiers(tmp);
    toggle();
    if (failures > 0) { System.out.println("FAILURES " + failures); System.exit(1); }
    System.out.println("PASS all");
  }

  // ------------------------------------------------------------------ defaults = constants
  static void defaults() {
    AcmGenome d = AcmGenome.defaults();
    AcmManeuverBrain mb = new AcmManeuverBrain();
    AcmPersona n = AcmPersona.neutral(1L);
    boolean persona = d.get(AcmGenome.REACTION_TICKS) == n.reactionTicks && d.get(AcmGenome.AIM_ERROR_DEG) == n.aimErrorDeg
        && d.get(AcmGenome.AGGRESSION) == n.aggression && d.get(AcmGenome.DISCIPLINE) == n.discipline
        && d.get(AcmGenome.RISK_TOLERANCE) == n.riskTolerance && d.get(AcmGenome.ALTITUDE_BIAS) == n.altitudeBias
        && d.get(AcmGenome.SPEED_BIAS) == n.speedBias && d.get(AcmGenome.MISTAKE_CHANCE) == n.mistakeChance;
    boolean brain = d.get(AcmGenome.FIRE_AGGR_OFFSET) == 0.0 && d.get(AcmGenome.CRANK_DEG) == AcmBrain.CRANK_DEG
        && d.get(AcmGenome.WVR_RANGE) == AcmBrain.WVR_RANGE && d.get(AcmGenome.SPIKED_CRANK_RANGE) == AcmBrain.SPIKED_CRANK_RANGE
        && d.get(AcmGenome.DEFEND_HOLD) == AcmBrain.DEFEND_HOLD && d.get(AcmGenome.EXTEND_TICKS) == AcmBrain.EXTEND_TICKS
        && d.get(AcmGenome.DECOY_GAP) == AcmBrain.DECOY_GAP && d.get(AcmGenome.DECOY_GAP_TERMINAL) == AcmBrain.DECOY_GAP_TERMINAL
        && d.get(AcmGenome.TERMINAL_TICKS) == AcmThreat.TERMINAL_TICKS && d.get(AcmGenome.TERMINAL_RANGE) == AcmThreat.TERMINAL_RANGE
        && d.get(AcmGenome.BFM_WVR_RANGE) == mb.wvrRange && d.get(AcmGenome.BFM_WVR_EXIT) == mb.wvrExitFactor
        && d.get(AcmGenome.BFM_MIN_HOLD) == AcmBfm.MIN_HOLD_TICKS && d.get(AcmGenome.BFM_CONFIRM) == AcmBfm.CONFIRM_TICKS
        && d.get(AcmGenome.SYNC_GAIN) == mb.syncGain
        && d.get(AcmGenome.M39_USE) == AcmDefense.M39_USE_DEFAULT
        && d.get(AcmGenome.CHAFF_ON_39) == AcmDefense.CHAFF_ON_39_DEFAULT;
    check(persona && brain, "genome defaults equal current constants", d.toJson());
    boolean inside = true;
    for (int i = 0; i < AcmGenome.COUNT; i++) {
      if (!(AcmGenome.MIN[i] <= AcmGenome.DEFAULTS[i] && AcmGenome.DEFAULTS[i] <= AcmGenome.MAX[i] && AcmGenome.MIN[i] < AcmGenome.MAX[i])) inside = false;
    }
    check(inside && AcmGenome.NAMES.length == AcmGenome.COUNT && AcmGenome.MIN.length == AcmGenome.COUNT
        && AcmGenome.MAX.length == AcmGenome.COUNT && AcmGenome.DEFAULTS.length == AcmGenome.COUNT, "every default inside its bounds", "");
    AcmPersona p = AcmPersona.fromGenome(d, 77L, AcmPersona.MIXED);
    check(p.reactionTicks == n.reactionTicks && p.aimErrorDeg == n.aimErrorDeg && p.aggression == n.aggression
        && p.discipline == n.discipline && p.riskTolerance == n.riskTolerance && p.altitudeBias == n.altitudeBias
        && p.speedBias == n.speedBias && p.mistakeChance == n.mistakeChance && p.seed == 77L,
        "persona from default genome == neutral persona", p.toJson());
    AcmGenome g = d.with(AcmGenome.REACTION_TICKS, 20).with(AcmGenome.AIM_ERROR_DEG, 4.0).with(AcmGenome.SPEED_BIAS, -3);
    AcmPersona q = AcmPersona.fromGenome(g, 78L, AcmPersona.ACE);
    check(q.reactionTicks == 20 && q.aimErrorDeg == 4.0 && q.speedBias == -3 && q.tier == AcmPersona.ACE,
        "persona uses the genome's fields", q.toJson());
    check(AcmGenome.value(null, AcmGenome.CRANK_DEG, 12.5) == 12.5 && AcmGenome.ticks(null, AcmGenome.DEFEND_HOLD, 7L) == 7L,
        "no genome -> lookup returns the live constant", "");
  }

  // ------------------------------------------------------------------ behaviour unchanged at defaults
  static List<String> brainTrace(AcmGenome g) {
    AcmManeuvers.set(null);
    AcmBrain b = new AcmBrain();
    b.genome(g);
    AcmWez w = AcmWez.fallback();
    AcmMissileSpec[] specs = new AcmMissileSpec[AcmKinds.COUNT];
    for (int k = 0; k < AcmKinds.COUNT; k++) specs[k] = AcmMissileSpec.defaults(k);
    List<String> out = new ArrayList<String>();
    int[] counts = new int[AcmKinds.COUNT];
    counts[AcmKinds.SARH] = 2;
    counts[AcmKinds.IR] = 2;
    for (int t = 0; t < 420; t++) {
      AcmSelf me = new AcmSelf(t * 2.5, 300, 0, 2.5, 0, 0, 1, 0, 0, 2.5, 60, t, 1L, 1);
      double tx = 7000 - t * 13.0;
      AcmContact tgt = new AcmContact(42L, tx, 310, 40, -2.5, 0, 0, Double.NaN, Double.NaN, Double.NaN, 20,
          tx - me.x < 1700, true, false, t);
      List<AcmContact> cs = new ArrayList<AcmContact>();
      cs.add(tgt);
      AcmThreatView v = AcmThreatView.NONE;
      if (t >= 120 && t < 150) v = new AcmThreatView(true, 1, 0, 0, 1200, 220, true, false, true);
      if (t >= 200 && t < 212) v = new AcmThreatView(true, 0.7, 0, 0.7, 250, 30, false, true, true);
      boolean spiked = t >= 60 && t < 100;
      AcmCommand c = b.tick(new AcmBrainInput(me, cs, v, t < 135, v.present ? AcmKinds.SARH : AcmKinds.NONE, spiked,
          AcmRwr.NONE, new AcmLoadout(counts.clone(), true), 42L, w, specs));
      if (c.fire && b.fireKind() != AcmKinds.NONE) {
        counts[b.fireKind()]--;
        b.onLaunched(me, b.fireKind(), 42L, tx - me.x, 2.5, specs[b.fireKind()], 3000, 1500);
      }
      out.add(String.format(Locale.ROOT, "%.9f %.9f %.9f %.9f %b %d %s %d", c.dx, c.dy, c.dz, c.speed, c.fire, c.decoy, c.mode, b.mode()));
    }
    return out;
  }

  static List<String> maneuverTrace(boolean withGenome, AcmGenome g) {
    AcmManeuverBrain brain = new AcmManeuverBrain();
    long id = 4242L;
    brain.setPersona(id, AcmPersona.neutral(id));
    if (withGenome) AcmGenomes.assign(id, g, null);
    List<String> out = new ArrayList<String>();
    try {
      double x = 0, z = 0, vx = 0, vz = 50;
      for (int t = 0; t < 300; t++) {
        AcmSelf self = new AcmSelf(x, 220, z, vx / S, 0, vz / S, vx / 50, 0, vz / 50, 50 / S, 0, t, id, 1);
        double bz = 1400 - t * 4.0;
        AcmContact bandit = new AcmContact(9L, 120, 225, bz, 0, 0, -45 / S, 0, 0, -1, 0, true, true, false, t);
        AcmCommand c = brain.maneuver(self, bandit, null, NO_THREAT, null);
        out.add(String.format(Locale.ROOT, "%.9f %.9f %.9f %.9f %s", c.dx, c.dy, c.dz, c.speed, c.mode));
        x += c.dx * 2.5;
        z += c.dz * 2.5;
        vx = c.dx * 50;
        vz = c.dz * 50;
      }
    } finally {
      AcmGenomes.release(id);
    }
    return out;
  }

  static void equivalence() {
    List<String> a = brainTrace(null), b = brainTrace(AcmGenome.defaults());
    check(a.equals(b), "brain: default genome flies exactly like no genome (420 ticks)", a.get(150));
    List<String> crank = brainTrace(AcmGenome.defaults().with(AcmGenome.CRANK_DEG, 30.0));
    check(!crank.equals(a), "brain: non-default genome changes brain behaviour (crank wired)", "");
    List<String> m0 = maneuverTrace(false, null), m1 = maneuverTrace(true, AcmGenome.defaults());
    check(m0.equals(m1), "maneuver: default genome thresholds fly exactly like the constants", m0.get(299));
    List<String> m2 = maneuverTrace(true, AcmGenome.defaults().with(AcmGenome.BFM_WVR_RANGE, 800.0));
    check(!m2.equals(m0), "maneuver: non-default genome changes BFM entry (wvr range wired)", "");
    AcmBfmState s1 = new AcmBfmState(), s2 = new AcmBfmState();
    boolean same = true;
    for (int t = 0; t < 300; t++) {
      int want = (t / 7) % 3 == 0 ? AcmBfm.LEAD : ((t / 5) % 2 == 0 ? AcmBfm.PURE : AcmBfm.BREAK);
      if (AcmBfm.decide(s1, want, t) != AcmBfm.decide(s2, want, t, AcmGenome.defaults().ticks(AcmGenome.BFM_MIN_HOLD),
          (int) AcmGenome.defaults().ticks(AcmGenome.BFM_CONFIRM))) same = false;
    }
    check(same && s1.switches == s2.switches, "BFM hysteresis overload with default genome == constants", "switches " + s1.switches);
    // threat terminal switch
    AcmThreat th = new AcmThreat();
    AcmSelf me = new AcmSelf(0, 300, 0, 2.5, 0, 0, 1, 0, 0, 2.5, 60, 100, 1L, 1);
    th.observe(new AcmMissileSighting(7, 280, 300, 0, -40, 0, 0, AcmKinds.IR, true, true, 100), 0, 300, 0);
    boolean termNull = th.evaluate(me, 2.9).terminal;
    th.genome(AcmGenome.defaults());
    boolean termDef = th.evaluate(me, 2.9).terminal;
    th.genome(AcmGenome.defaults().with(AcmGenome.TERMINAL_RANGE, 150).with(AcmGenome.TERMINAL_TICKS, 30));
    boolean termTight = th.evaluate(me, 2.9).terminal;
    check(termNull && termDef && !termTight, "threat: BREAK switch distance/time-to-go come from the genome", termNull + "/" + termDef + "/" + termTight);
    AcmBrain fb = new AcmBrain();
    fb.aggression(0.4);
    double f0 = fb.fireAggression();
    fb.genome(AcmGenome.defaults());
    double f1 = fb.fireAggression();
    fb.genome(AcmGenome.defaults().with(AcmGenome.FIRE_AGGR_OFFSET, 0.3));
    check(f0 == 0.4 && f1 == 0.4 && Math.abs(fb.fireAggression() - 0.7) < 1e-12, "fire aggression offset (0 at default)", f0 + "/" + f1 + "/" + fb.fireAggression());
  }

  // ------------------------------------------------------------------ bounds / mutation / crossover
  static void bounds() {
    double[] wild = new double[AcmGenome.COUNT];
    for (int i = 0; i < wild.length; i++) wild[i] = (i % 2 == 0) ? 1e9 : -1e9;
    wild[3] = Double.NaN;
    AcmGenome c = AcmGenome.of(wild, AcmTier.MIXED, "wild");
    boolean ok = true;
    for (int i = 0; i < AcmGenome.COUNT; i++) {
      double want = i == 3 ? AcmGenome.DEFAULTS[3] : ((i % 2 == 0) ? AcmGenome.MAX[i] : AcmGenome.MIN[i]);
      if (c.get(i) != want) ok = false;
    }
    check(ok, "of(): values clamped into bounds, NaN -> default", c.toJson());
    AcmGenome rt = AcmGenome.fromJson(c.toJson(), AcmTier.MIXED, "");
    check(rt.sameValues(c), "genome toJson/fromJson round trip", "");
    Map<String, Object> partial = new java.util.LinkedHashMap<String, Object>();
    partial.put("crankDeg", Double.valueOf(55));
    partial.put("aggression", "0.9");
    partial.put("bogus", Double.valueOf(1));
    partial.put("reactionTicks", Double.valueOf(-50));
    AcmGenome pm = AcmGenome.fromMap(partial, AcmTier.MIXED, "");
    check(pm.get(AcmGenome.CRANK_DEG) == 55 && pm.get(AcmGenome.AGGRESSION) == 0.9 && pm.get(AcmGenome.REACTION_TICKS) == 6
        && pm.get(AcmGenome.WVR_RANGE) == AcmBrain.WVR_RANGE, "fromMap: known keys, strings ok, missing -> default, clamped", pm.toJson());
    AcmRng rng = new AcmRng(5L);
    int[] all = AcmEvolution.allFields();
    AcmGenome g = AcmGenome.defaults();
    boolean in = true, moved = true;
    for (int k = 0; k < 2000; k++) {
      AcmGenome m = AcmEvolution.mutate(g, rng, all, 0.5, 0.3, "m");
      if (m.sameValues(g)) moved = false;
      for (int i = 0; i < AcmGenome.COUNT; i++) if (m.get(i) < AcmGenome.MIN[i] || m.get(i) > AcmGenome.MAX[i]) in = false;
      g = m;
    }
    check(in, "mutation stays inside bounds (2000 steps, sigma 0.5)", g.toJson());
    check(moved, "mutation always moves at least one field", "");
    AcmGenome base = AcmGenome.defaults();
    boolean masked = true;
    for (int k = 0; k < 200; k++) {
      AcmGenome m = AcmEvolution.mutate(base, rng, AcmGenome.MANEUVER_SUBSET, 0.3, 0.5, "m");
      for (int i = 0; i < AcmGenome.COUNT; i++) {
        boolean inMask = false;
        for (int j : AcmGenome.MANEUVER_SUBSET) if (j == i) inMask = true;
        if (!inMask && m.get(i) != base.get(i)) masked = false;
      }
    }
    check(masked, "mutation only touches masked fields (offline maneuver subset)", "");
    AcmGenome pa = AcmGenome.defaults(), pb = AcmGenome.of(AcmGenome.MAX, AcmTier.MIXED, "max");
    boolean fromParents = true, mixed = false;
    for (int k = 0; k < 50; k++) {
      AcmGenome x = AcmEvolution.crossover(pa, pb, rng, all);
      int fa = 0, fbn = 0;
      for (int i = 0; i < AcmGenome.COUNT; i++) {
        if (x.get(i) == pa.get(i)) fa++;
        else if (x.get(i) == pb.get(i)) fbn++;
        else fromParents = false;
      }
      if (fa > 0 && fbn > 0) mixed = true;
    }
    check(fromParents && mixed, "crossover takes each field from one parent and mixes both", "");
    List<AcmGenome> p1 = AcmEvolution.initial(AcmGenome.defaults(), 8, AcmRng.forGeneration(9L, 0), all);
    List<AcmGenome> p2 = AcmEvolution.initial(AcmGenome.defaults(), 8, AcmRng.forGeneration(9L, 0), all);
    boolean rep = p1.size() == 8 && p1.get(0).sameValues(AcmGenome.defaults());
    for (int i = 0; i < 8; i++) rep &= p1.get(i).sameValues(p2.get(i));
    double[] f = {1, 5, 3, 2, 8, 0, 4, 6};
    List<AcmGenome> n1 = AcmEvolution.next(p1, f, 1, AcmRng.forGeneration(9L, 1), all);
    List<AcmGenome> n2 = AcmEvolution.next(p2, f, 1, AcmRng.forGeneration(9L, 1), all);
    for (int i = 0; i < 8; i++) rep &= n1.get(i).sameValues(n2.get(i));
    check(rep, "seeded RNG: same seed -> same population and children", "");
    check(n1.get(0).sameValues(p1.get(4)) && n1.get(1).sameValues(p1.get(7)) && AcmEvolution.elites(8) == 2,
        "top-k elites carried unchanged (k = pop/4)", "");
    AcmGenome j1 = AcmGenome.defaults().jitter(11L, 0.06), j2 = AcmGenome.defaults().jitter(11L, 0.06), j3 = AcmGenome.defaults().jitter(12L, 0.06);
    boolean jb = j1.sameValues(j2) && !j1.sameValues(j3);
    for (int i = 0; i < AcmGenome.COUNT; i++) {
      double lim = i < AcmGenome.PERSONA_COUNT ? 0.06 * (AcmGenome.MAX[i] - AcmGenome.MIN[i]) + 1e-12 : 0.0;
      if (Math.abs(j1.get(i) - AcmGenome.DEFAULTS[i]) > lim) jb = false;
    }
    check(jb, "per-ship jitter: deterministic, persona-only, <= 6% of range", j1.toJson());
  }

  // ------------------------------------------------------------------ fitness ordering
  static AcmRoundResult r(int k, int l, int a, int h, int in, int s, int eng, int fight) {
    return new AcmRoundResult(k, l, a, h, in, s, eng, fight, false);
  }

  static AcmRoundResult r(int k, int l, int a, int h, int in, int s, int eng, int fight, int firstKill, int el, int ea) {
    return new AcmRoundResult(k, l, a, h, in, s, eng, fight, false, firstKill, el, ea);
  }

  static AcmRoundResult r(int k, int l, int a, int h, int in, int s, int eng, int fight, int firstKill, int el, int ea,
      int yoyo, int lag, int scissors) {
    return new AcmRoundResult(k, l, a, h, in, s, eng, fight, false, firstKill, el, ea, yoyo, lag, scissors);
  }

  static AcmRoundResult r(int k, int l, int a, int h, int in, int s, int eng, int fight, int firstKill, int el, int ea,
      int yoyo, int lag, int scissors, int gunHits) {
    return new AcmRoundResult(k, l, a, h, in, s, eng, fight, false, firstKill, el, ea, yoyo, lag, scissors, gunHits);
  }

  static double score(AcmRoundResult... rs) {
    List<AcmRoundResult> l = new ArrayList<AcmRoundResult>();
    for (AcmRoundResult x : rs) l.add(x);
    return AcmFitness.score(l);
  }

  static void fitness() {
    double k2 = score(r(2, 0, 4, 2, 2, 2, 2000, 4000)), k1 = score(r(1, 0, 4, 1, 2, 2, 2000, 4000));
    check(k2 > k1, "more kills -> better", k2 + " > " + k1);
    double trade = score(r(1, 1, 4, 1, 2, 1, 1600, 4000));
    double never = score(r(0, 0, 0, 0, 0, 0, 0, 6000));
    check(trade > never, "never-engage is penalized below an even trade (no 'never fight' optimum)", trade + " > " + never);
    double run = score(r(0, 0, 0, 0, 1, 1, 200, 6000));
    double fight0 = score(r(0, 0, 2, 0, 1, 1, 3000, 6000));
    check(fight0 > run, "disengaging (low engagement share) scores below staying in the fight", fight0 + " > " + run);
    // same kill, same hit rate (1/2): only the missiles spent per kill differ
    double lean = score(r(1, 0, 2, 1, 1, 1, 2000, 4000)), waste = score(r(1, 0, 10, 5, 1, 1, 2000, 4000));
    check(lean > waste, "ammo waste penalized (same kill, more missiles)", lean + " > " + waste);
    double lose = score(r(1, 2, 4, 1, 3, 1, 2000, 4000));
    check(score(r(1, 0, 4, 1, 3, 3, 2000, 4000)) > lose, "losses weigh against", "");
    check(score(r(1, 0, 4, 1, 4, 4, 2000, 4000)) > score(r(1, 0, 4, 1, 4, 1, 2000, 4000)), "inbound survival counts", "");
    check(score(r(0, 0, 4, 4, 0, 0, 2000, 4000)) > score(r(0, 0, 4, 0, 0, 0, 2000, 4000)), "hit rate counts", "");
    double earlyA = score(r(1, 0, 2, 1, 2, 2, 2000, 4800, 200, 0, 0));
    double earlyB = score(r(1, 0, 2, 1, 2, 2, 2000, 4800, 2200, 0, 0));
    check(Math.abs(earlyA - earlyB) < 1.0e-9, "early kills share a fixed bonus", earlyA + " vs " + earlyB);
    check(AcmFitness.W_EARLY > 0.0
        && Math.abs(AcmFitness.timeTerm(r(1, 0, 2, 1, 2, 2, 2000, 4800, 200, 0, 0)) - AcmFitness.W_EARLY) < 1.0e-9,
        "early kill earns a fixed bonus", "");
    double lateA = score(r(1, 0, 2, 1, 2, 2, 2000, 4800, 2500, 0, 0));
    double lateB = score(r(1, 0, 2, 1, 2, 2, 2000, 4800, 4000, 0, 0));
    check(lateA > lateB, "later in the second half scores lower", lateA + " > " + lateB);
    check(earlyA > lateA, "an early kill scores above a late kill", earlyA + " > " + lateA);
    double timeout = score(r(0, 0, 0, 0, 0, 0, 0, 4800));
    double earlyNoKill = score(r(0, 0, 0, 0, 0, 0, 0, 2400));
    check(earlyNoKill > timeout, "4 min timeout takes the full late penalty", earlyNoKill + " > " + timeout);
    check(AcmFitness.timeTerm(r(0, 0, 0, 0, 0, 0, 0, 400)) == 0.0, "no kill in the first half: no time term", "");
    check(Math.abs(AcmFitness.timeTerm(r(0, 0, 0, 0, 0, 0, 0, 4800)) + AcmFitness.W_LATE) < 1.0e-9,
        "timeout full late", "");
    check(AcmFitness.W_EARLY < AcmFitness.W_KILL && AcmFitness.W_LATE < AcmFitness.W_KILL
        && AcmFitness.W_LATE < AcmFitness.W_LOSS, "time weights below a kill and below dying", "");
    double empty = score(r(0, 0, 0, 0, 4, 4, 2000, 4000, -1, 6, 6));
    double half = score(r(0, 0, 0, 0, 2, 2, 2000, 4000, -1, 3, 6));
    check(empty > half, "emptying enemy racks while surviving scores higher", empty + " > " + half);
    check(empty > score(r(0, 1, 0, 0, 4, 0, 2000, 4000, -1, 6, 6)), "exhaust bonus requires own survival", "");
    check(empty > score(r(0, 0, 0, 0, 0, 0, 2000, 4000, -1, 6, 6)), "exhaust bonus requires inbound", "");
    check(AcmFitness.exhaustTerm(r(0, 0, 0, 0, 4, 4, 2000, 4000, -1, 6, 0)) == 0.0, "unknown enemy rack is not full exhaust", "");
    double noTry = score(r(1, 0, 2, 1, 2, 2, 2000, 4000));
    double oneTry = score(r(1, 0, 2, 1, 2, 2, 2000, 4000, -1, 0, 0, 40, 0, 0));
    double farm = score(r(1, 0, 2, 1, 2, 2, 2000, 4000, -1, 0, 0, 5000, 0, 0));
    double three = score(r(1, 0, 2, 1, 2, 2, 2000, 4000, -1, 0, 0, 40, 40, 40));
    double flicker = score(r(1, 0, 2, 1, 2, 2, 2000, 4000, -1, 0, 0, 5, 5, 5));
    check(oneTry > noTry, "holding a new tactic scores higher", oneTry + " > " + noTry);
    check(Math.abs(farm - oneTry) < 1.0e-9, "extra ticks on the same tactic do not farm", farm + " vs " + oneTry);
    check(three > oneTry, "trying all three new tactics scores higher than one", three + " > " + oneTry);
    check(Math.abs(flicker - noTry) < 1.0e-9, "sub-hold flicker does not count as trying", flicker + " vs " + noTry);
    check(AcmFitness.tryTerm(r(0, 0, 0, 0, 0, 0, 0, 4000, -1, 0, 0, 11, 11, 11)) == 0.0
        && AcmFitness.tryTerm(r(0, 0, 0, 0, 0, 0, 0, 4000, -1, 0, 0, 12, 0, 0)) == AcmFitness.W_TRY / 3.0,
        "try term needs TRY_MIN_TICKS per card", "");
    check(AcmFitness.W_TRY < AcmFitness.W_KILL && AcmFitness.W_TRY <= AcmFitness.W_EXHAUST + 1.0e-9,
        "try bonus is smaller than a kill", "");
    double noGun = score(r(1, 0, 2, 1, 2, 2, 2000, 4000));
    double someGun = score(r(1, 0, 2, 1, 2, 2, 2000, 4000, -1, 0, 0, 0, 0, 0, 3));
    double capGun = score(r(1, 0, 2, 1, 2, 2, 2000, 4000, -1, 0, 0, 0, 0, 0, 8));
    double sprayGun = score(r(1, 0, 2, 1, 2, 2, 2000, 4000, -1, 0, 0, 0, 0, 0, 80));
    check(someGun > noGun, "gun hits score higher", someGun + " > " + noGun);
    check(capGun > someGun, "more gun hits up to the cap score higher", capGun + " > " + someGun);
    check(Math.abs(sprayGun - capGun) < 1.0e-9, "gun hits past the cap do not farm", sprayGun + " vs " + capGun);
    check(AcmFitness.gunTerm(r(0, 0, 0, 0, 0, 0, 0, 4000, -1, 0, 0, 0, 0, 0, 0)) == 0.0
        && Math.abs(AcmFitness.gunTerm(r(0, 0, 0, 0, 0, 0, 0, 4000, -1, 0, 0, 0, 0, 0, 4)) - AcmFitness.W_GUN * 0.5) < 1.0e-9
        && Math.abs(AcmFitness.gunTerm(r(0, 0, 0, 0, 0, 0, 0, 4000, -1, 0, 0, 0, 0, 0, 8)) - AcmFitness.W_GUN) < 1.0e-9,
        "gun term is hits / GUN_CAP up to W_GUN", "");
    check(AcmFitness.W_GUN < AcmFitness.W_KILL && AcmFitness.W_GUN < AcmFitness.W_HIT + 1.0e-9,
        "gun bonus is smaller than a kill", "");
    check(AcmFitness.score(new ArrayList<AcmRoundResult>()) == AcmFitness.NO_DATA, "no valid rounds -> NO_DATA", "");
    check(AcmFitness.W_LOSS > AcmFitness.W_KILL, "loss weight > kill weight", "");
    check(AcmFitness.W_HIT > 4.0 && AcmFitness.W_SURVIVE > 3.0, "hit and inbound survival weights raised", "");
    Map<String, Object> old = new HashMap<String, Object>();
    old.put("kills", Integer.valueOf(1));
    old.put("losses", Integer.valueOf(0));
    old.put("launched", Integer.valueOf(2));
    old.put("hits", Integer.valueOf(1));
    old.put("inbound", Integer.valueOf(1));
    old.put("survived", Integer.valueOf(1));
    old.put("engagementTicks", Integer.valueOf(100));
    old.put("fightTicks", Integer.valueOf(2000));
    AcmRoundResult loaded = AcmRoundResult.fromMap(old);
    check(loaded.firstKillTick == -1 && loaded.enemyLaunched == 0 && loaded.enemyAmmo == 0
        && loaded.yoyoTicks == 0 && loaded.lagTicks == 0 && loaded.scissorsTicks == 0
        && loaded.gunHits == 0 && loaded.coopKills == 0 && AcmFitness.tryTerm(loaded) == 0.0 && AcmFitness.gunTerm(loaded) == 0.0
        && Math.abs(AcmFitness.timeTerm(loaded) - AcmFitness.W_EARLY) < 1.0e-9,
        "old run.json without TTK/exhaust/try/gun/coop fields still loads", "");
    double solo = score(r(1, 0, 2, 1, 2, 2, 2000, 4000));
    AcmRoundResult coopR = new AcmRoundResult(1, 0, 2, 1, 2, 2, 2000, 4000, false, -1, 0, 0, 0, 0, 0, 0, 1);
    double coop = AcmFitness.score(java.util.Collections.singletonList(coopR));
    check(coop > solo, "cooperative kill scores higher than a solo kill", coop + " > " + solo);
    check(Math.abs(AcmFitness.score(java.util.Collections.singletonList(coopR)) - solo - AcmFitness.W_COOP) < 1.0e-9,
        "coop term is W_COOP per shared kill", "");
    check(AcmFitness.W_COOP < AcmFitness.W_KILL && AcmFitness.W_COOP > 0.0, "coop bonus is smaller than a kill", "");
  }

  static void opening() {
    check(AcmTrainRanges.TAOV_EXPIRE_M == 550.0, "TAOV expireDistance is 550",
        "" + AcmTrainRanges.TAOV_EXPIRE_M);
    boolean has500 = false;
    boolean has800 = false;
    boolean inside = false;
    for (int i = 0; i < AcmTrainRanges.allowedCount(); i++) {
      double g = AcmTrainRanges.allowedAt(i);
      if (Math.abs(g - 500.0) < 0.5) has500 = true;
      if (Math.abs(g - 800.0) < 0.5) has800 = true;
      if (g < AcmTrainRanges.TAOV_EXPIRE_M) inside = true;
    }
    check(!has500 && has800 && !inside, "500 dropped, 800 kept",
        "count=" + AcmTrainRanges.allowedCount());
    check(Math.abs(AcmTrainRanges.pick(42L) - AcmTrainRanges.pick(42L)) < 1.0e-9,
        "same seed same opening gap", "");
    boolean differ = false;
    for (long s = 1L; s < 200L; s++) {
      if (Math.abs(AcmTrainRanges.pick(s) - AcmTrainRanges.pick(s + 17L)) > 0.5) {
        differ = true;
        break;
      }
    }
    check(differ, "two rounds can have different opening gaps", "");
    boolean leaked = false;
    for (long s = 0L; s < 64L; s++) {
      if (AcmTrainRanges.pick(s) < AcmTrainRanges.TAOV_EXPIRE_M) leaked = true;
    }
    check(!leaked, "seed pick stays outside the TAOV protect circle", "");
  }

  static void modes() {
    check(AcmTrainModes.count() == 3 && AcmTrainModes.at(0) == 1 && AcmTrainModes.at(2) == 3,
        "modes are 1/2/3", "");
    check(AcmTrainModes.pick(42L) == AcmTrainModes.pick(42L), "same seed same mode", "");
    boolean seen1 = false, seen2 = false, seen3 = false;
    for (long s = 0L; s < 80L; s++) {
      int p = AcmTrainModes.pick(s);
      if (p == 1) seen1 = true;
      if (p == 2) seen2 = true;
      if (p == 3) seen3 = true;
      if (p < 1 || p > 3) check(false, "mode pick in 1..3", "" + p);
    }
    check(seen1 && seen2 && seen3, "seed pick covers 1v1, 2v2 and 3v3", "");
    check(!AcmTrainModes.label(2).equals(AcmTrainModes.label(1)), "mode labels differ", AcmTrainModes.label(2));
  }

  // ------------------------------------------------------------------ state machine
  /** Synthetic round: better aggression -> more kills (lets the loop be checked without a game). */
  static AcmRoundResult synth(AcmTrainPlan p) {
    AcmGenome candidate = p.candidateOnBlue ? p.candidateGenome : p.opponentGenome;
    double a = candidate.get(AcmGenome.AGGRESSION);
    double aim = candidate.get(AcmGenome.AIM_ERROR_DEG);
    int kills = (a > 0.6 ? 1 : 0) + (aim < 1.0 ? 1 : 0);
    int losses = p.vsChampion ? 1 : 0;
    return new AcmRoundResult(kills, losses, 2 + losses, kills, 2, 2 - losses, 1500, 4000, p.vsChampion);
  }

  static void stateMachine() {
    AcmTrainConfig cfg = AcmTrainConfig.parse("taov:f16 taov:mig29 2v2 3 2 4 77", "run-a");
    check(cfg.perSide == 2 && cfg.generations == 3 && cfg.roundsPerCandidate == 4 && cfg.population == 4 && cfg.seed == 77L
        && cfg.blueUnit.equals("taov:f16"), "train args parse (2v2 3 gens 2 requested -> 4 paired rounds pop 4 seed 77)", "");
    AcmTrainConfig dflt = AcmTrainConfig.parse("taov:a taov:b 1v1 5 4", "run-b");
    check(dflt.population == AcmTrainConfig.DEFAULT_POPULATION && dflt.seed == AcmTrainConfig.DEFAULT_SEED && dflt.perSide == 1,
        "train defaults population 8 / seed 1001 / 1v1 -> 1 per side", "");
    AcmTrainConfig t3 = AcmTrainConfig.parse("taov:a taov:b 3v3 5 4", "x");
    check(t3.perSide == 3 && !t3.modeMix && t3.mode().equals("3v3"), "train accepts locked 3v3", t3.mode());
    AcmTrainConfig mix = AcmTrainConfig.parse("taov:a taov:b mix 2 2", "mx");
    check(mix.modeMix && mix.mode().equals("mix") && mix.spawnPerSide() == 3, "finite mix randomizes per round", mix.mode());
    Map<String, Object> oldMap = new java.util.LinkedHashMap<String, Object>();
    oldMap.put("runId", "old");
    oldMap.put("blueUnit", "taov:a");
    oldMap.put("redUnit", "taov:b");
    oldMap.put("mode", "1v1");
    oldMap.put("generations", Integer.valueOf(2));
    oldMap.put("roundsPerCandidate", Integer.valueOf(2));
    oldMap.put("population", Integer.valueOf(4));
    oldMap.put("seed", Long.valueOf(1L));
    AcmTrainConfig oldLock = AcmTrainConfig.fromMap(oldMap);
    check(!oldLock.modeMix && oldLock.perSide == 1, "old run.json without modeMix stays locked 1v1", oldLock.mode());
    AcmTrainState st = AcmTrainState.create(cfg, null, null);
    AcmTrainPlan p0 = st.nextPlan();
    check(p0.generation == 0 && p0.candidate == 0 && p0.round == 0 && p0.vsChampion && p0.opponentGenome != null
        && p0.candidateGenome.sameValues(AcmGenome.defaults()), "first plan: gen0 cand0 round0 vs champion(default)", p0.label());
    // seeds shared across candidates; champion/legacy alternate half/half
    Set<Long> g0seeds = new HashSet<Long>();
    int champ = 0, legacy = 0, plans = 0;
    AcmTrainPlan previous = null;
    AcmTrainPlan p = p0;
    while (p != null && p.generation == 0 && !p.validation) {
      g0seeds.add(Long.valueOf(p.seed));
      if ((p.round & 1) == 0) {
        check(p.candidateOnBlue && p.blueAcm(), "first leg candidate blue ACM", p.label());
        previous = p;
      } else {
        check(!p.candidateOnBlue && p.redAcm() && p.blueAcm() == p.vsChampion,
            "return leg candidate red; legacy switch follows opponent", p.label());
        check(p.seed == previous.seed && p.perSide == previous.perSide && p.vsChampion == previous.vsChampion
            && p.opponentGenome.sameValues(previous.candidateGenome)
            && (p.vsChampion ? p.candidateGenome.sameValues(previous.opponentGenome) : p.candidateGenome == null),
            "same-seed pair swaps genomes with identical opponent and geometry", p.label());
      }
      if (p.vsChampion) { champ++; check(p.opponentGenome != null, "champion round has genome", ""); } else { legacy++; }
      plans++;
      boolean gen = st.onRound(p, false, synth(p));
      if (plans < cfg.population * cfg.roundsPerCandidate) check(!gen, "no generation change mid-generation", "plan " + plans);
      else check(gen && st.generation() == 1 && st.history().size() == 1, "generation advances after pop x rounds valid rounds", "plans " + plans);
      p = st.nextPlan();
    }
    check(g0seeds.size() == 2 && champ == 8 && legacy == 8, "all candidates share the generation's 2 seeds; half vs champion, half vs legacy",
        g0seeds + " champ " + champ + " legacy " + legacy);
    check(st.champion() != null && !Double.isNaN(st.championFitness()) && st.ranked().size() == 4, "champion + ranking after gen 0", st.describe());
    while (st.nextPlan() != null && st.nextPlan().validation) {
      AcmTrainPlan vp = st.nextPlan(); st.onRound(vp, false, synth(vp), synth(vp));
    }
    // ABORT not counted: same round retried, then skipped
    AcmTrainPlan a = st.nextPlan();
    long valid = st.validTotal();
    st.onRound(a, true, null);
    AcmTrainPlan a2 = st.nextPlan();
    check(a2.candidate == a.candidate && a2.round == a.round && a2.attempt == 1 && a2.seed == a.seed && st.validTotal() == valid
        && st.abortedTotal() == 1, "ABORT not counted: the same round is retried", a2.label());
    st.onRound(a2, true, null);
    AcmTrainPlan a3 = st.nextPlan();
    st.onRound(a3, true, null);
    AcmTrainPlan a4 = st.nextPlan();
    check(a3.attempt == 2 && (a4.round != a.round || a4.candidate != a.candidate) && st.validTotal() == valid,
        "after " + AcmTrainState.MAX_RETRIES + " retries the round is skipped (never counted)", a4.label());
    check(!st.onRound(a, false, synth(a)) && st.validTotal() == valid, "stale plan result ignored", "");
    // stop / resume
    st.stop("test");
    check(st.nextPlan() == null && st.status().equals(AcmTrainState.STOPPED), "stop: no further rounds", st.describe());
    check(st.resume() && st.nextPlan() != null && st.nextPlan().candidate == a4.candidate && st.nextPlan().round == a4.round,
        "resume continues at the same candidate/round", st.describe());
    st.pause("server stop");
    check(st.nextPlan() == null && st.status().equals(AcmTrainState.PAUSED), "pause (session end) stops rounds", "");
    st.resume();
    int guard = 0;
    while ((p = st.nextPlan()) != null && guard++ < 1000) st.onRound(p, false, synth(p));
    check(st.done() && st.nextPlan() == null && st.history().size() == 3 && !st.resume(), "done after all generations", st.describe());
    List<AcmGenome> best = st.best(3);
    check(best.size() == 3 && !best.get(0).sameValues(best.get(1)) && !best.get(1).sameValues(best.get(2)), "best 3 distinct genomes", "");
    AcmTierBook book = AcmTierBook.parse(st.exportTiers(), AcmTierBook.SOURCE_WORLD);
    check(book.has(AcmTier.ROOKIE) && book.has(AcmTier.VETERAN) && book.has(AcmTier.ACE)
        && book.tier(AcmTier.ACE).sameValues(best.get(0)) && book.tier(AcmTier.ROOKIE).sameValues(best.get(2)),
        "export: ace = best, veteran = 2nd, rookie = 3rd, loadable as tiers.json", "");
    String csv = st.generationCsv();
    check(csv.startsWith("gen,best,mean,validRounds,abortedRounds,reactionTicks") && csv.trim().split("\n").length == 4,
        "generations.csv: header + one row per generation", csv.split("\n")[0]);
  }

  static void hallMeet() {
    check(AcmTrainHall.due(2) && AcmTrainHall.due(4) && !AcmTrainHall.due(1) && !AcmTrainHall.due(3),
        "hall every two completed generations", "");
    AcmTrainConfig cfg = AcmTrainConfig.parse("taov:a taov:b 1v1 6 2 4 9", "hall");
    AcmTrainState st = AcmTrainState.create(cfg, null, null);
    int gens = 0;
    int guard = 0;
    AcmTrainPlan p;
    while ((p = st.nextPlan()) != null && gens < 2 && guard++ < 200) {
      check(!p.hall, "no hall before two champions", p.label());
      if (st.onRound(p, false, synth(p))) gens++;
    }
    check(gens == 2 && st.hallSize() == 2, "two generation champions enter the hall", "" + st.hallSize());
    while (st.nextPlan() != null && st.nextPlan().validation) {
      AcmTrainPlan vp = st.nextPlan();
      st.onRound(vp, false, synth(vp), synth(vp));
    }
    AcmTrainPlan meet = st.nextPlan();
    check(meet != null && meet.hall && meet.perSide == 1 && meet.vsChampion && meet.opponentGenome != null,
        "after two gens the next plan is a 1v1 champion meet", meet == null ? "null" : meet.label());
    List<AcmTrainPlan> a = AcmTrainHall.plans(st.hall(), cfg.seed, 2);
    List<AcmTrainPlan> b = AcmTrainHall.plans(st.hall(), cfg.seed, 2);
    check(a.size() == 1 && b.size() == 1 && a.get(0).seed == b.get(0).seed && a.get(0).candidateGenome.sameValues(b.get(0).candidateGenome),
        "two champions -> one 1v1 pair, seeded", "" + a.size());
    st.onRound(meet, false, synth(meet), synth(meet));
    check(!st.nextPlan().hall, "meet ends and the next generation resumes", st.describe());
    List<Map<String, Object>> six = new ArrayList<Map<String, Object>>();
    for (int i = 0; i < 6; i++) {
      Map<String, Object> e = new java.util.LinkedHashMap<String, Object>();
      e.put("gen", Integer.valueOf(i));
      e.put("fitness", Double.valueOf(10 + i));
      e.put("genome", AcmGenome.defaults().with(AcmGenome.CRANK_DEG, 40 + i).toMap());
      six.add(e);
    }
    boolean has2 = false, has3 = false, has1 = false;
    for (int mid = 0; mid < 24; mid++) {
      int fmt = AcmTrainHall.pickFormat(3L, mid, 6);
      if (fmt == 1) has1 = true;
      if (fmt == 2) has2 = true;
      if (fmt == 3) has3 = true;
    }
    check(has1 && has2 && has3, "six champions can draw 1v1, 2v2 or 3v3 meets", "");
    List<AcmTrainPlan> rr = AcmTrainHall.plans(six, 1L, 0);
    int pairs = 0;
    for (int i = 0; i < 4; i++) for (int j = i + 1; j < 4; j++) pairs++;
    int fmt0 = AcmTrainHall.pickFormat(1L, 0, 6);
    if (fmt0 == 1) check(rr.size() == pairs, "1v1 meet is each pair once among last 4", "" + rr.size());
    if (fmt0 == 2) check(rr.size() == 1 && rr.get(0).perSide == 2 && rr.get(0).blueSlots.length == 2,
        "2v2 meet is one team fight", rr.get(0).label());
    if (fmt0 == 3) check(rr.size() == 1 && rr.get(0).perSide == 3 && rr.get(0).blueSlots.length == 3,
        "3v3 meet is one team fight", rr.get(0).label());
  }

  static void resumeAndFiles(Path tmp) throws Exception {
    AcmTrainConfig cfg = AcmTrainConfig.parse("taov:a taov:b 1v1 3 3 6 5", "20261017-000000-s5");
    AcmTrainState full = AcmTrainState.create(cfg, null, null);
    AcmTrainState part = AcmTrainState.create(cfg, null, null);
    AcmTrainPlan p;
    int n = 0;
    while ((p = part.nextPlan()) != null && n < 9) {
      part.onRound(p, n % 7 == 3, n % 7 == 3 ? null : synth(p));
      n++;
    }
    Path dir = AcmTrainFiles.runDir(tmp, cfg.runId);
    part.pause("server stop");
    AcmTrainFiles.save(dir, part);
    check(Files.isRegularFile(dir.resolve("run.json")) && Files.isRegularFile(dir.resolve("generations.csv"))
        && Files.isRegularFile(dir.resolve("champions.json")), "files: run.json, generations.csv, champions.json written", dir.toString());
    AcmTrainState back = AcmTrainFiles.load(dir);
    check(back.status().equals(AcmTrainState.PAUSED) && back.generation() == part.generation() && back.candidate() == part.candidate()
        && back.round() == part.round() && back.validTotal() == part.validTotal() && back.abortedTotal() == part.abortedTotal(),
        "run.json restores position / counters", back.describe());
    check(back.toJson().equals(part.toJson()), "run.json round trip is lossless", "");
    check(AcmTrainFiles.latestRun(tmp) != null && AcmTrainFiles.latestRun(tmp).equals(dir), "latest run found for train status", "");
    // the resumed run must end exactly like an uninterrupted one
    n = 0;
    while ((p = full.nextPlan()) != null) {
      full.onRound(p, n % 7 == 3 && n < 9, (n % 7 == 3 && n < 9) ? null : synth(p));
      n++;
    }
    back.resume();
    while ((p = back.nextPlan()) != null) back.onRound(p, false, synth(p));
    check(full.done() && back.done() && full.champion().sameValues(back.champion()) && full.generationCsv().equals(back.generationCsv()),
        "resume from persisted state == uninterrupted run (same champion, same generations.csv)",
        full.describe() + " || " + back.describe());
    Path ex = AcmTrainFiles.exportTiers(tmp, "my best!", back);
    check(ex.getFileName().toString().equals("my_best_.tiers.json") && ex.getParent().getFileName().toString().equals("export")
        && AcmTierBook.parse(new String(Files.readAllBytes(ex), StandardCharsets.UTF_8), "world").has(AcmTier.ACE),
        "train export writes acm-train/export/<name>.tiers.json", ex.toString());
    check(AcmTrainFiles.safeName("../x") .equals("__x") || !AcmTrainFiles.safeName("../x").contains("/"), "export name sanitised", AcmTrainFiles.safeName("../x"));
  }

  static void continuous(Path tmp) throws Exception {
    AcmTrainConfig start = AcmTrainConfig.parse("start taov:a taov:b 1v1 2 4 11", "inf");
    check(start.infinite() && start.generations == 0 && start.roundsPerCandidate == 4 && start.population == 4
        && start.seed == 11L && start.modeMix, "train start omits gens and mixes 1v1/2v2/3v3", start.mode());
    AcmTrainConfig dfltR = AcmTrainConfig.parse("start taov:a taov:b 2v2", "inf0");
    check(dfltR.infinite() && dfltR.roundsPerCandidate == AcmTrainConfig.DEFAULT_ROUNDS
        && dfltR.population == AcmTrainConfig.DEFAULT_POPULATION && dfltR.modeMix && dfltR.spawnPerSide() == 3,
        "train start defaults rounds/pop and always mixes", "");
    AcmTrainConfig oldZero = AcmTrainConfig.parse("taov:a taov:b 1v1 0 2", "z");
    check(oldZero.infinite() && oldZero.roundsPerCandidate == 4, "0 gens is infinite", "");
    AcmTrainConfig old = AcmTrainConfig.parse("taov:a taov:b 1v1 3 2", "f");
    check(!old.infinite() && old.generations == 3, "old gens form still finite", "");
    AcmTrainState st = AcmTrainState.create(start, null, null);
    int gens = 0;
    int pub = 0;
    int nopub = 0;
    int guard = 0;
    while (guard++ < 200) {
      AcmTrainPlan p = st.nextPlan();
      check(p != null && !st.done(), "infinite generations do not mark done", st.describe());
      boolean gen = st.onRound(p, false, synth(p));
      if (gen) {
        gens++;
        if (st.consumeProgress()) pub++;
        else nopub++;
        if (gens >= 3) break;
      }
    }
    check(gens >= 3 && !st.done() && st.nextPlan() != null, "infinite keeps planning after several generations",
        st.describe());
    check(pub == 0, "training score alone cannot publish", "pub=" + pub);
    check(!st.consumeProgress(), "no extra publish without new progress", "");
    boolean refused = false;
    try { AcmTrainFiles.writeProgress(tmp.resolve("progress-world"), tmp.resolve("progress-run"), st); }
    catch (IllegalStateException expected) { refused = true; }
    check(refused, "unvalidated progress cannot write production book", "");
    st.stop("train stop");
    check(st.nextPlan() == null && st.status().equals(AcmTrainState.STOPPED) && !st.done(),
        "stop ends an infinite run", st.describe());
    AcmTrainState ab = AcmTrainState.create(AcmTrainConfig.parse("start taov:a taov:b 1v1 2 4 3", "ab"), null, null);
    int ag = 0;
    while (ag++ < 80) {
      AcmTrainPlan p = ab.nextPlan();
      boolean gen = ab.onRound(p, true, null);
      if (gen) break;
    }
    check(!ab.consumeProgress(), "ABORT-only generation is not progress", ab.describe());
  }

  // ------------------------------------------------------------------ loop improves a synthetic objective
  static void evolutionImproves() {
    AcmTrainConfig cfg = AcmTrainConfig.parse("taov:a taov:b 1v1 12 2 8 3", "syn");
    AcmTrainState st = AcmTrainState.create(cfg, null, null);
    AcmTrainPlan p;
    while ((p = st.nextPlan()) != null) {
      AcmGenome g = p.candidateOnBlue ? p.candidateGenome : p.opponentGenome;
      // smooth synthetic objective: kills grow as crankDeg -> 55 and decoyGap -> 15
      double q = 1.0 - Math.abs(g.get(AcmGenome.CRANK_DEG) - 55) / 30 - Math.abs(g.get(AcmGenome.DECOY_GAP) - 15) / 50;
      int kills = (int) Math.max(0, Math.round(q * 3));
      st.onRound(p, false, new AcmRoundResult(kills, 0, Math.max(2, kills), kills, 1, 1, 2000, 4000, p.vsChampion));
    }
    double first = ((Number) st.history().get(0).get("mean")).doubleValue();
    double last = ((Number) st.history().get(st.history().size() - 1).get("mean")).doubleValue();
    check(last > first, "evolution loop raises mean fitness on a synthetic objective", first + " -> " + last);
  }

  // ------------------------------------------------------------------ per-side mapping
  static void mapping() {
    AcmGenomes.clearAll();
    AcmTierBook.install(null);
    AcmGenome g = AcmGenome.defaults().with(AcmGenome.CRANK_DEG, 33);
    AcmGenomes.assign(101L, g, Boolean.TRUE);
    AcmGenomes.assign(202L, null, Boolean.FALSE);
    AcmGenomes.noteTactic(101L, AcmGenomes.TACTIC_YOYO);
    AcmGenomes.noteTactic(101L, AcmGenomes.TACTIC_YOYO);
    AcmGenomes.noteTactic(202L, AcmGenomes.TACTIC_LAG);
    AcmGenomes.noteTactic(303L, AcmGenomes.TACTIC_SCISSORS);
    check(AcmGenomes.yoyoTicksMatching(g) == 2 && AcmGenomes.lagTicks(202L) == 1 && AcmGenomes.scissorsTicks(303L) == 0,
        "tactic ticks follow assigned ships and ignore unassigned", "");
    check(AcmGenomes.effective(101L, AcmTier.MIXED) == g && AcmGenomes.acmOverride(101L) == Boolean.TRUE,
        "bench side genome + ACM on assigned to blue ship", "");
    check(AcmGenomes.effective(202L, AcmTier.MIXED) == null && AcmGenomes.acmOverride(202L) == Boolean.FALSE,
        "legacy side: no genome, ACM forced off", "");
    check(AcmGenomes.effective(303L, AcmTier.MIXED) == null && AcmGenomes.acmOverride(303L) == null,
        "unassigned ship: no genome, follows /radar_acm", "");
    AcmManeuverBrain mb = new AcmManeuverBrain();
    check(mb.genome(101L) == g && mb.persona(101L).aggression == g.get(AcmGenome.AGGRESSION), "maneuver brain uses the side genome", "");
    AcmGenomes.release(101L);
    AcmGenomes.release(202L);
    check(AcmGenomes.effective(101L, AcmTier.MIXED) == null && AcmGenomes.acmOverride(202L) == null && AcmGenomes.assignedCount() == 0
        && AcmGenomes.yoyoTicksMatching(g) == 0 && AcmGenomes.yoyoTicks(101L) == 0,
        "mapping cleared after the round", "");
    check(mb.genome(101L) == null, "maneuver brain drops the genome once cleared (rebuilds persona)", "");
    AcmGenomes.assign(1L, g, Boolean.TRUE);
    AcmGenomes.clearAll();
    check(AcmGenomes.assignedCount() == 0, "clearAll (session end / server stop)", "");
  }

  // ------------------------------------------------------------------ tiers.json priority / reload
  static void tiers(Path tmp) {
    AcmGenome ace = AcmGenome.defaults().with(AcmGenome.REACTION_TICKS, 6).with(AcmGenome.AIM_ERROR_DEG, 0.4);
    AcmGenome vet = AcmGenome.defaults();
    AcmGenome rook = AcmGenome.defaults().with(AcmGenome.REACTION_TICKS, 22).with(AcmGenome.AIM_ERROR_DEG, 4.5);
    String world = AcmTierBook.toJson(rook, vet, ace, "world test");
    String jar = AcmTierBook.toJson(null, AcmGenome.defaults().with(AcmGenome.CRANK_DEG, 58), null, "jar test");
    StringBuilder log = new StringBuilder();
    AcmTierBook w = AcmTierBook.choose(world, jar, log);
    check(w != null && w.source.equals(AcmTierBook.SOURCE_WORLD), "tiers: world file wins over jar", w == null ? "null" : w.describe());
    AcmTierBook tr = AcmTierBook.choose(world, jar, jar, log);
    check(tr != null && tr.source.equals(AcmTierBook.SOURCE_TRAIN),
        "tiers: train-current wins over world and jar", tr == null ? "null" : tr.describe());
    AcmTierBook j = AcmTierBook.choose(null, jar, log);
    check(j != null && j.source.equals(AcmTierBook.SOURCE_JAR) && j.tier(AcmTier.ACE).get(AcmGenome.CRANK_DEG) == 58,
        "tiers: jar used when no world file; missing tier -> nearest present", j == null ? "null" : j.describe());
    AcmTierBook broken = AcmTierBook.choose("{not json", jar, log);
    check(broken != null && broken.source.equals(AcmTierBook.SOURCE_JAR) && log.toString().contains("world tiers.json ignored"),
        "tiers: unreadable world file falls back to jar (logged)", log.toString().trim());
    check(AcmTierBook.choose(null, null, null) == null, "tiers: neither -> none (generated personas)", "");
    boolean emptyBad = false;
    try { AcmTierBook.parse("{\"version\":1}", "x"); } catch (IllegalArgumentException e) { emptyBad = true; }
    check(emptyBad, "tiers.json without any tier rejected", "");
    // installed book drives effective genomes; generated personas when none
    AcmGenomes.clearAll();
    AcmTierBook.install(null);
    AcmManeuverBrain mb = new AcmManeuverBrain();
    mb.setDifficultyTier(AcmPersona.ROOKIE);
    AcmPersona gen = mb.persona(555L);
    check(mb.genome(555L) == null && gen.toMap().equals(AcmPersona.generate(555L, AcmPersona.ROOKIE).toMap()),
        "no tiers.json: personas stay generated (pre-training behaviour)", gen.toJson());
    AcmTierBook.install(w);
    AcmGenome eff = AcmGenomes.effective(555L, AcmTier.ROOKIE);
    double dReact = Math.abs(eff.get(AcmGenome.REACTION_TICKS) - 22);
    check(eff.tier == AcmTier.ROOKIE && dReact <= 0.06 * 18 + 1e-9 && eff.get(AcmGenome.CRANK_DEG) == rook.get(AcmGenome.CRANK_DEG)
        && AcmGenomes.effective(555L, AcmTier.ROOKIE) == eff, "tier rookie -> rookie genome with small per-ship jitter (cached)", eff.toJson());
    check(mb.genome(555L) == eff && mb.persona(555L).tier == AcmPersona.ROOKIE, "maneuver brain picks up the tier genome", "");
    AcmGenome other = AcmGenomes.effective(556L, AcmTier.ROOKIE);
    check(!other.sameValues(eff), "different ships fly slightly different jitter", "");
    int[] cnt = new int[3];
    for (long id = 1; id <= 3000; id++) cnt[AcmGenomes.effective(id, AcmTier.MIXED).tier]++;
    check(Math.abs(cnt[0] / 3000.0 - 0.3) < 0.05 && Math.abs(cnt[1] / 3000.0 - 0.5) < 0.05 && Math.abs(cnt[2] / 3000.0 - 0.2) < 0.05,
        "tier mixed samples rookie/veteran/ace ~30/50/20", cnt[0] + "/" + cnt[1] + "/" + cnt[2]);
    // reload: new book -> cached genome replaced, brain rebuilds persona
    AcmTierBook.install(AcmTierBook.parse(AcmTierBook.toJson(ace, ace, ace, "reloaded"), AcmTierBook.SOURCE_WORLD));
    AcmGenome eff2 = AcmGenomes.effective(555L, AcmTier.ROOKIE);
    check(eff2 != eff && Math.abs(eff2.get(AcmGenome.REACTION_TICKS) - 6) <= 0.06 * 18 + 1e-9 && mb.genome(555L) == eff2,
        "tier reload: new file takes effect without restart", eff2.toJson());
    AcmGenomes.assign(555L, vet, Boolean.TRUE);
    check(AcmGenomes.effective(555L, AcmTier.ROOKIE) == vet, "bench assignment wins over the tier book", "");
    AcmGenomes.clearAll();
    AcmTierBook.install(null);
    check(AcmGenomes.effective(555L, AcmTier.ROOKIE) == null && mb.genome(555L) == null, "uninstall -> back to generated personas", "");
  }

  // ------------------------------------------------------------------ per-ship toggle / training override
  static void toggle() {
    net.minecraft.server.MinecraftServer server = new net.minecraft.server.MinecraftServer();
    net.minecraft.server.level.ServerLevel lvl = server.overworld();
    AcmToggle.refresh(server);
    check(!AcmToggle.enabled(lvl) && !AcmToggle.enabled(lvl, 9L), "global off, no override -> off", "");
    AcmGenomes.assign(9L, AcmGenome.defaults(), Boolean.TRUE);
    AcmGenomes.assign(10L, null, Boolean.FALSE);
    check(AcmToggle.enabled(lvl, 9L) && !AcmToggle.enabled(lvl, 10L) && !AcmToggle.enabled(lvl, 11L),
        "training forces ACM on (blue) / off (legacy red) per ship", "");
    AcmSavedData.get(server).setEnabled(true);
    AcmToggle.refresh(server);
    check(AcmToggle.enabled(lvl, 9L) && !AcmToggle.enabled(lvl, 10L) && AcmToggle.enabled(lvl, 11L), "global on: legacy side still off", "");
    AcmGenomes.clearAll();
    check(AcmToggle.enabled(lvl, 10L) == AcmToggle.enabled(lvl), "no override -> exactly the global switch", "");
    AcmSavedData.get(server).setAggression(0.9);
    AcmToggle.refresh(server);
    AcmToggle.trainingAggression(0.5);
    double during = AcmToggle.aggression();
    AcmToggle.trainingAggression(Double.NaN);
    check(during == 0.5 && AcmToggle.aggression() == 0.9 && AcmSavedData.get(server).aggression() == 0.9 && !AcmToggle.trainingOverride(),
        "training aggression override is in-memory and restored (saved value untouched)", during + " -> " + AcmToggle.aggression());
  }
}
