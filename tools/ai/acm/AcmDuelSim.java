import com.yourname.radaraddon.ai.acm.AcmCommand;
import com.yourname.radaraddon.ai.acm.AcmContact;
import com.yourname.radaraddon.ai.acm.AcmGenome;
import com.yourname.radaraddon.ai.acm.AcmGenomes;
import com.yourname.radaraddon.ai.acm.AcmSelf;
import com.yourname.radaraddon.ai.acm.AcmThreatView;
import com.yourname.radaraddon.ai.acm.maneuver.AcmEnergy;
import com.yourname.radaraddon.ai.acm.maneuver.AcmEnergyState;
import com.yourname.radaraddon.ai.acm.maneuver.AcmGeometry;
import com.yourname.radaraddon.ai.acm.maneuver.AcmManeuverBrain;
import com.yourname.radaraddon.ai.acm.maneuver.AcmVec;
import com.yourname.radaraddon.ai.acm.train.AcmRoundResult;

import java.util.Random;

/**
 * Point-mass WVR duel simulator shared by tools/ai/test_acm_a3a4.py (maneuver regression) and
 * tools/ai/acm_train_offline.py (pre-training). Drives the REAL maneuver classes (AcmManeuverBrain, energy,
 * BFM, personas) through the real contract types; physics is TAOV-like (nose turns at the energy-limited rate,
 * energy model sets speed). No missiles, no radar, no terrain: a sim is NOT the game, so offline results are a
 * pre-train only and must be confirmed with in-game bench rounds.
 *
 * <p>Craft A always flies the ACM maneuver brain (genome via AcmGenomes when given, else its generated persona).
 * Craft B is either the naive baseline (pure pursuit at constant throttle, the legacy stand-in) or a second ACM
 * pilot with its own genome. Contract speeds are blocks/tick; SimCraft physics is blocks/second.
 */
public final class AcmDuelSim {
  public static final int DUEL_TICKS = 1200;
  /** Consecutive control-zone ticks that count as a gun kill (training mode). */
  public static final int KILL_TICKS = 30;
  /** Range for the engagement-time share (same as BenchAcmTally.ENGAGE_RANGE). */
  public static final double ENGAGE_RANGE = 3000.0;
  public static final double BASELINE_SPEED = 58.0;
  public static final double PROPOSED_SPEED = 52.0;
  static final AcmThreatView NO_THREAT = new AcmThreatView(false, 0, 0, 0, 0, 0, false, false, false);

  private AcmDuelSim() {
  }

  public static long idA(long seed) {
    return 1000L + seed * 7L;
  }

  public static final long ID_B = 5L;

  /**
   * One duel. {@code seed} fixes the start geometry (same draws as the original A3/A4 test). genomeA / genomeB
   * null = no genome (generated persona). oppAcm false = B is the pure-pursuit baseline (genomeB ignored).
   * stopOnKill true (training) ends at the first gun kill or crash; false (regression) flies all ticks.
   */
  public static DuelResult duel(long seed, AcmGenome genomeA, boolean oppAcm, AcmGenome genomeB, boolean stopOnKill) {
    return duel(seed, genomeA, true, genomeB, oppAcm, stopOnKill);
  }

  /** Physical A/B controllers are independent so training can put its candidate on either side. */
  public static DuelResult duel(long seed, AcmGenome genomeA, boolean ownAcm, AcmGenome genomeB,
      boolean oppAcm, boolean stopOnKill) {
    Random rnd = new Random(seed * 7919L + 13L);
    AcmManeuverBrain brain = new AcmManeuverBrain();
    double alt = 220 + rnd.nextDouble() * 80;
    long ida = idA(seed);
    SimCraft a = new SimCraft(ida, 1, new AcmVec(0, alt, 0), new AcmVec(0, 0, 1).rotateY(rnd.nextDouble() * 360), 50);
    double brg = rnd.nextDouble() * 360, dist = 600 + rnd.nextDouble() * 900;
    AcmVec bp = new AcmVec(0, 220 + rnd.nextDouble() * 80, 0).add(new AcmVec(0, 0, dist).rotateY(brg));
    SimCraft b = new SimCraft(ID_B, 2, bp, new AcmVec(0, 0, 1).rotateY(rnd.nextDouble() * 360), 50);
    if (ownAcm) AcmGenomes.assign(ida, genomeA, Boolean.TRUE);
    if (oppAcm) AcmGenomes.assign(ID_B, genomeB, Boolean.TRUE);
    DuelResult r = new DuelResult();
    int runA = 0, runB = 0;
    boolean inA = false, inB = false;
    try {
      for (int t = 0; t < DUEL_TICKS; t++) {
        AcmCommand cmd = ownAcm
            ? brain.maneuver(a.self(t), b.contact(t), null, NO_THREAT, a.pursuit(b, PROPOSED_SPEED, t))
            : a.pursuit(b, BASELINE_SPEED, t);
        AcmCommand cb = oppAcm
            ? brain.maneuver(b.self(t), a.contact(t), null, NO_THREAT, b.pursuit(a, PROPOSED_SPEED, t))
            : b.pursuit(a, BASELINE_SPEED, t);
        a.step(new AcmVec(cmd.dx, cmd.dy, cmd.dz), cmd.speed);
        b.step(new AcmVec(cb.dx, cb.dy, cb.dz), cb.speed);
        boolean za = AcmGeometry.inControlZone(a.pos, a.nose, b.pos, b.nose);
        boolean zb = AcmGeometry.inControlZone(b.pos, b.nose, a.pos, a.nose);
        if (za) r.czA++;
        if (zb) r.czB++;
        if (za && !inA) r.attemptsA++;
        if (zb && !inB) r.attemptsB++;
        inA = za;
        inB = zb;
        runA = za ? runA + 1 : 0;
        runB = zb ? runB + 1 : 0;
        if (a.pos.distance(b.pos) <= ENGAGE_RANGE) r.engageTicks++;
        r.spdA += a.st.speed;
        r.spdB += b.st.speed;
        r.spdN++;
        r.minSpdA = Math.min(r.minSpdA, a.st.speed);
        r.ticks++;
        if (a.pos.y < 2) { r.crashA++; break; }
        if (b.pos.y < 2) { r.crashB++; break; }
        if (stopOnKill && runA >= KILL_TICKS) { r.killA++; break; }
        if (stopOnKill && runB >= KILL_TICKS) { r.killB++; break; }
      }
      r.yoyoTicks = AcmGenomes.yoyoTicks(ida);
      r.lagTicks = AcmGenomes.lagTicks(ida);
      r.scissorsTicks = AcmGenomes.scissorsTicks(ida);
      r.yoyoTicksB = AcmGenomes.yoyoTicks(ID_B);
      r.lagTicksB = AcmGenomes.lagTicks(ID_B);
      r.scissorsTicksB = AcmGenomes.scissorsTicks(ID_B);
    } finally {
      AcmGenomes.release(ida);
      AcmGenomes.release(ID_B);
    }
    return r;
  }
}

/** Duel statistics; {@link #toRound} maps them onto the training fitness inputs. */
final class DuelResult {
  long czA, czB, ticks, spdN, engageTicks;
  double spdA, spdB, minSpdA = 1e9;
  int crashA, crashB, killA, killB, attemptsA, attemptsB;
  int yoyoTicks, lagTicks, scissorsTicks;
  int yoyoTicksB, lagTicksB, scissorsTicksB;

  /** A's view: kills = gun kills + B crashed; launched = control-zone entries; inbound = B's entries. */
  AcmRoundResult toRound(boolean vsChampion) {
    int kills = killA + crashB;
    int losses = killB + crashA;
    return new AcmRoundResult(kills, losses, attemptsA, killA, attemptsB, attemptsB - killB, (int) engageTicks,
        (int) ticks, vsChampion, kills > 0 ? (int) ticks : -1, 0, 0, yoyoTicks, lagTicks, scissorsTicks);
  }

  AcmRoundResult toRound(boolean vsChampion, boolean blue) {
    if (blue) return toRound(vsChampion);
    int kills = killB + crashA;
    return new AcmRoundResult(kills, killA + crashB, attemptsB, killB, attemptsA, attemptsA - killA,
        (int) engageTicks, (int) ticks, vsChampion, kills > 0 ? (int) ticks : -1, 0, 0,
        yoyoTicksB, lagTicksB, scissorsTicksB);
  }
}

final class SimCraft {
  final long id; final int team; AcmVec pos; AcmVec nose; final AcmEnergy en = AcmEnergy.fighter(); final AcmEnergyState st;

  SimCraft(long id, int team, AcmVec pos, AcmVec nose, double speed) {
    this.id = id; this.team = team; this.pos = pos; this.nose = nose.norm(); this.st = new AcmEnergyState(speed);
  }

  /** Contract edge: physics state is blocks/second, AcmSelf/AcmContact carry blocks/tick. */
  AcmSelf self(long t) {
    AcmVec v = nose.scale(st.speed / 20.0);
    return new AcmSelf(pos.x, pos.y, pos.z, v.x, v.y, v.z, nose.x, nose.y, nose.z, st.speed / 20.0, 0.0, t, id, team);
  }

  AcmContact contact(long t) {
    AcmVec v = nose.scale(st.speed / 20.0);
    return new AcmContact(id, pos.x, pos.y, pos.z, v.x, v.y, v.z, nose.x, nose.y, nose.z, 0.0, true, true, false, t);
  }

  /** Naive baseline: point the nose straight at the target, constant throttle (speed given in blocks/second). */
  AcmCommand pursuit(SimCraft other, double speedBps, long t) {
    AcmVec d = other.pos.sub(pos).norm(nose);
    return new AcmCommand(d.x, d.y, d.z, speedBps / 20.0, false, 0L, 0, "pure");
  }

  /** Point-mass physics: TAOV turns at the energy-limited rate, energy model sets speed. throttle = contract blocks/tick. */
  void step(AcmVec dir, double throttleBpt) {
    double throttle = throttleBpt * 20.0;
    double maxT = en.maxTurnRateDeg(st.speed);
    AcmVec next = AcmGeometry.rotateToward(nose, en.limitPitch(dir, st.speed), maxT, null);
    double turn = AcmVec.angleDeg(nose, next);
    double climb = next.y * st.speed / 20.0;
    en.step(st, turn, climb, 1.0, throttle);
    nose = next;
    pos = pos.addScaled(nose, st.speed / 20.0);
  }
}
