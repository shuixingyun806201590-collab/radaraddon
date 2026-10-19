import com.yourname.radaraddon.ai.acm.AcmGenome;
import com.yourname.radaraddon.ai.acm.train.AcmFitness;
import com.yourname.radaraddon.ai.acm.train.AcmRoundResult;
import com.yourname.radaraddon.ai.acm.train.AcmTrainConfig;
import com.yourname.radaraddon.ai.acm.train.AcmTrainPlan;
import com.yourname.radaraddon.ai.acm.train.AcmTrainState;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Offline PRE-TRAINING driver (tools/ai/acm_train_offline.py compiles and runs it). Runs the SAME training state
 * machine, fitness and evolution as the in-game {@code /radar_acm train} (AcmTrainState / AcmFitness /
 * AcmEvolution), but each "round" is an {@link AcmDuelSim} duel instead of a bench round, and only the
 * maneuver-relevant genome fields (AcmGenome.MANEUVER_SUBSET) are bred; missile / defense thresholds stay at
 * their defaults because the sim has no missiles. The sim is not the game: use the output as a starting point
 * and confirm with in-game training / bench rounds.
 *
 * <p>args: generations population duelsPerCandidate seed outTiersPath heldOutDuels
 */
public final class AcmOfflineTrain {
  private AcmOfflineTrain() {
  }

  public static void main(String[] args) throws Exception {
    int gens = Integer.parseInt(args[0]);
    int pop = Integer.parseInt(args[1]);
    int duels = Integer.parseInt(args[2]);
    long seed = Long.parseLong(args[3]);
    Path out = Paths.get(args[4]);
    int heldOut = Integer.parseInt(args[5]);
    AcmTrainConfig cfg = new AcmTrainConfig("offline-s" + seed, "sim:fighter", "sim:fighter", 1, gens, duels, pop, seed);
    AcmTrainState st = AcmTrainState.create(cfg, AcmGenome.defaults(), AcmGenome.MANEUVER_SUBSET);
    long t0 = System.nanoTime();
    long n = 0;
    AcmTrainPlan p;
    while ((p = st.nextPlan()) != null) {
      DuelResult r = AcmDuelSim.duel(p.seed, p.candidateGenome, p.blueAcm(), p.opponentGenome, p.redAcm(), true);
      n++;
      boolean blueResult = p.hall || p.validation || p.candidateOnBlue;
      if (st.onRound(p, false, r.toRound(p.vsChampion, blueResult), r.toRound(p.vsChampion, false))) {
        Map<String, Object> h = st.history().get(st.history().size() - 1);
        System.out.println(String.format(Locale.ROOT, "GEN %s best %.4f mean %.4f", h.get("gen"),
            ((Number) h.get("best")).doubleValue(), ((Number) h.get("mean")).doubleValue()));
      }
      // Simulation-only incumbent. Never writes/installs the world's production tier book.
      if (st.consumeProgress()) st.acknowledgePublication();
    }
    double secs = (System.nanoTime() - t0) / 1e9;
    double def = heldOut(AcmGenome.defaults(), heldOut, seed);
    double champ = heldOut(st.champion(), heldOut, seed);
    System.out.println(String.format(Locale.ROOT, "HELDOUT default %.4f champion %.4f duels %d", def, champ, heldOut));
    System.out.println(String.format(Locale.ROOT, "DUELS %d seconds %.2f", n, secs));
    if (out.getParent() != null) Files.createDirectories(out.getParent());
    Files.write(out, st.exportTiers().getBytes(StandardCharsets.UTF_8));
    System.out.println("TIERS " + out.toAbsolutePath());
    System.out.println("CHAMPION " + st.champion().toJson());
  }

  /** Fixed reference: unseen same-seed pairs, candidate on both physical sides against each reference. */
  static double heldOut(AcmGenome g, int n, long seed) {
    List<AcmRoundResult> rs = new ArrayList<AcmRoundResult>();
    for (int i = 0; i < n; i++) {
      long s = 7_000_000L + seed * 131L + i / 2;
      boolean acm = ((i / 2) & 1) == 0;
      boolean blue = (i & 1) == 0;
      rs.add(AcmDuelSim.duel(s, blue ? g : AcmGenome.defaults(), blue || acm,
          blue ? AcmGenome.defaults() : g, !blue || acm, true).toRound(acm, blue));
    }
    return AcmFitness.score(rs);
  }
}
