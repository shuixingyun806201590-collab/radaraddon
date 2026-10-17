"""PL-008 A3+A4: compile the real ACM maneuver classes against the REAL contract classes from ai/acm and check
energy, geometry, BFM selection, hysteresis, personas, reaction delay, threat pass-through,
a point-mass duel simulator against a naive pure-pursuit baseline (tools/ai/acm/AcmDuelSim.java, shared with
tools/ai/acm_train_offline.py), and two-ship deconfliction.
Mutation demos (energy bleed off, hysteresis off, same split side, reaction off) must fail.

Contract units (AcmUnits): speeds/velocities in AcmSelf/AcmContact/AcmCommand are blocks/TICK. The harness
feeds contract units and converts its point-mass physics (blocks/second, like TAOV) at the SimCraft edge.
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def tool(name: str) -> str:
    """--jdk, then JAVA_HOME, then PATH; with or without .exe (W1/EW-10 convention)."""
    jdk = None
    if '--jdk' in sys.argv:
        jdk = sys.argv[sys.argv.index('--jdk') + 1]
    jdk = jdk or os.environ.get('JAVA_HOME')
    if jdk:
        for cand in (name, name + '.exe'):
            path = Path(jdk) / 'bin' / cand
            if path.exists():
                return str(path)
    found = shutil.which(name)
    if found:
        return found
    raise SystemExit('No ' + name + ' found; pass --jdk <JDK 17> or set JAVA_HOME')


PKG = ROOT / 'src/main/java/com/yourname/radaraddon/ai/acm/maneuver'
REAL = sorted(PKG.glob('*.java'))
CONTRACT_DIR = ROOT / 'src/main/java/com/yourname/radaraddon/ai/acm'
CONTRACT = ['AcmSelf', 'AcmContact', 'AcmThreatView', 'AcmCommand', 'AcmManeuverHook', 'AcmManeuvers', 'AcmUnits',
            # ACM training: genome lookup used by AcmPersona / AcmManeuverBrain (null = constants).
            'AcmGenome', 'AcmGenomes', 'AcmTierBook', 'AcmJson', 'AcmTier']

HARNESS = r'''
import com.yourname.radaraddon.ai.acm.AcmCommand;
import com.yourname.radaraddon.ai.acm.AcmContact;
import com.yourname.radaraddon.ai.acm.AcmManeuvers;
import com.yourname.radaraddon.ai.acm.AcmSelf;
import com.yourname.radaraddon.ai.acm.AcmThreatView;
import com.yourname.radaraddon.ai.acm.maneuver.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public final class AcmA3A4Harness {
  static int failures = 0;
  /** Contract speeds are blocks/tick; the literals below are written in blocks/second and divided by S. */
  static final double S = 20.0;
  static final AcmThreatView NO_THREAT = new AcmThreatView(false, 0, 0, 0, 0, 0, false, false, false);

  static void check(boolean ok, String label, String detail) {
    System.out.println((ok ? "ok   " : "FAIL ") + label + " :: " + detail);
    if (!ok) failures++;
  }

  public static void main(String[] args) {
    energy();
    geometry();
    bfmCases();
    tactics();
    hysteresis();
    persona();
    reaction();
    threatPass();
    duels();
    twoShip();
    pairTactics();
    if (failures > 0) { System.out.println("FAILURES " + failures); System.exit(1); }
    System.out.println("PASS all");
  }

  static void energy() {
    AcmEnergy en = AcmEnergy.fighter();
    AcmEnergyState s = new AcmEnergyState(52.0);
    for (int i = 0; i < 100; i++) en.step(s, en.maxTurnRateDeg(s.speed), 0.0, 1.0, en.vMax);
    double turned = s.speed;
    check(turned < 52.0 - 8.0, "energy bleed in sustained hard turn", "52 -> " + turned);
    for (int i = 0; i < 300; i++) en.step(s, 0.0, 0.0, 1.0, en.vMax);
    check(s.speed > 55.0, "energy recovers in straight flight", turned + " -> " + s.speed);
    AcmEnergyState sus = new AcmEnergyState(40.0);
    for (int i = 0; i < 200; i++) en.step(sus, en.sustainedTurnRateDeg(sus.speed) * 0.98, 0.0, 1.0, en.vMax);
    check(sus.speed >= 39.5, "sustained turn rate does not bleed", "40 -> " + sus.speed);
    double best = 0, bestV = 0;
    for (double v = 16; v <= 72; v += 0.5) { double r = en.maxTurnRateDeg(v); if (r > best) { best = r; bestV = v; } }
    check(Math.abs(bestV - en.vCorner) < 0.6, "turn-rate curve peaks at corner speed", "peak " + best + " @ " + bestV);
    check(en.maxTurnRateDeg(en.vStall + 2) < 0.5 * en.rMax, "low speed is sluggish", "" + en.maxTurnRateDeg(en.vStall + 2));
    check(en.maxTurnRateDeg(en.vMax) < en.rMax, "above corner turn rate falls", "" + en.maxTurnRateDeg(en.vMax));
    AcmEnergyState lv = new AcmEnergyState(50.0), cl = new AcmEnergyState(50.0), dv = new AcmEnergyState(50.0);
    for (int i = 0; i < 40; i++) { en.step(lv, 0, 0, 1, en.vMax); en.step(cl, 0, 1.0, 1, en.vMax); en.step(dv, 0, -1.0, 1, en.vMax); }
    check(cl.speed < lv.speed - 3.0, "climbing trades speed", "level " + lv.speed + " climb " + cl.speed);
    check(dv.speed > lv.speed + 2.0, "diving gains speed", "dive " + dv.speed);
    AcmEnergyState idle = new AcmEnergyState(58.0);
    for (int i = 0; i < 80; i++) en.step(idle, 0, 0, 1, 40.0);
    check(Math.abs(idle.speed - 40.0) < 0.5, "throttle back settles at target", "" + idle.speed);
    AcmEnergyState chunk = new AcmEnergyState(52.0), fine = new AcmEnergyState(52.0);
    en.step(chunk, 5.0, 4.0, 4.0, en.vMax);
    for (int i = 0; i < 4; i++) en.step(fine, 5.0, 1.0, 1.0, en.vMax);
    check(Math.abs(chunk.speed - fine.speed) < 1e-9, "dt integration matches per-tick", chunk.speed + " vs " + fine.speed);
    check(AcmEnergy.forAirframe(AcmEnergy.HELI) == null, "helicopter excluded", "");
    AcmEnergy atk = AcmEnergy.attacker();
    check(atk.maxTurnRateDeg(atk.vCorner) < en.maxTurnRateDeg(en.vCorner) && atk.vMax < en.vMax,
        "attacker is slower and duller", atk.rMax + "/" + atk.vMax);
  }

  static void geometry() {
    AcmVec own = new AcmVec(0, 100, 0), nose = new AcmVec(0, 0, 1);
    AcmVec away = new AcmVec(0, 100, 500);
    check(AcmGeometry.ataDeg(own, nose, away) < 1e-6 && AcmGeometry.aspectDeg(own, away, new AcmVec(0, 0, 1)) < 1e-6,
        "tail chase ata=0 aspect=0", "");
    check(Math.abs(AcmGeometry.aspectDeg(own, away, new AcmVec(0, 0, -1)) - 180) < 1e-6, "head-on aspect=180", "");
    AcmVec vo = new AcmVec(0, 0, 50), vt = new AcmVec(40, 0, 0);
    AcmVec near = new AcmVec(0, 100, 200), far = new AcmVec(0, 100, 1000);
    double ln = AcmGeometry.leadPoint(own, vo, near, vt, AcmGeometry.GUN_MUZZLE, 1.0).sub(near).length();
    double lf = AcmGeometry.leadPoint(own, vo, far, vt, AcmGeometry.GUN_MUZZLE, 3.0).sub(far).length();
    check(ln < 40 && lf > 3 * ln, "gun lead from time of flight (not fixed 1 s)", "200: " + ln + " 1000: " + lf);
    double ti = AcmGeometry.interceptTime(own, 50, new AcmVec(0, 100, 500), AcmVec.ZERO, 30);
    check(Math.abs(ti - 10.0) < 1e-6, "intercept time", "" + ti);
    double rr = AcmGeometry.rangeRate(own, vo, away, new AcmVec(0, 0, 30));
    check(Math.abs(rr + 20) < 1e-6, "range rate", "" + rr);
    AcmVec v0 = new AcmVec(0, 0, 46), v1 = v0.rotateY(3.0);
    AcmVec c = AcmGeometry.turnCenter(own, v0, v1, 1.0);
    double rExp = AcmEnergy.turnRadius(46, 3.0);
    check(c != null && Math.abs(c.distance(own) - rExp) < 1e-6 && Math.abs(c.y - own.y) < 1e-6, "turn circle", "R " + rExp);
    AcmVec tgt = new AcmVec(0, 100, 200), th = new AcmVec(0, 0, 1);
    check(AcmGeometry.himInMyZone(own, nose, tgt, th), "he is in my control zone", "");
    check(!AcmGeometry.meInHisZone(own, nose, tgt, th), "I am not in his", "");
    check(AcmGeometry.meInHisZone(tgt, th, own, nose), "symmetry: he is behind me", "");
    AcmVec rot = AcmGeometry.rotateToward(nose, new AcmVec(1, 0, 0), 5.0, null);
    check(Math.abs(AcmVec.angleDeg(nose, rot) - 5.0) < 1e-6, "rotateToward limited", "");
    AcmVec back = AcmGeometry.rotateToward(nose, new AcmVec(0, 0, -1), 5.0, AcmVec.UP);
    check(Math.abs(AcmVec.angleDeg(nose, back) - 5.0) < 1e-6 && Math.abs(back.y) < 1e-9, "rotateToward antiparallel", back.toString());
  }

  static int mode(AcmVec own, AcmVec nose, double v, AcmVec tgt, AcmVec th, double hv, int cur, long age) {
    return mode(own, nose, v, tgt, th, hv, cur, age, null, null);
  }

  static int mode(AcmVec own, AcmVec nose, double v, AcmVec tgt, AcmVec th, double hv, int cur, long age,
                  AcmTacticSense sense, AcmPilotMemory mem) {
    AcmEnergy en = AcmEnergy.fighter();
    AcmRelative r = AcmGeometry.relative(own, nose, nose.scale(v), tgt, th.scale(hv), th);
    return AcmBfm.desiredMode(r, v, hv, own.y, en, AcmPersona.neutral(1), cur, age, false, sense, mem);
  }

  static void bfmCases() {
    AcmVec own = new AcmVec(0, 200, 0), n = new AcmVec(0, 0, 1);
    int m;
    m = mode(own, n, 50, new AcmVec(0, 200, -300), new AcmVec(0, 0, 1), 55, 0, 0);
    check(m == AcmBfm.BREAK, "bfm break: bandit in rear quarter within range", AcmBfm.name(m));
    m = mode(own, n, 50, new AcmVec(0, 200, -900), new AcmVec(0, 0, 1), 55, 0, 0);
    check(m != AcmBfm.BREAK, "bfm no break when bandit is far", AcmBfm.name(m));
    m = mode(own, n, 52, new AcmVec(0, 200, 300), new AcmVec(0, 0, 1), 38, 0, 0);
    check(m == AcmBfm.HIGH_YOYO, "bfm high yo-yo on fast closing tail", AcmBfm.name(m));
    AcmTacticSense turning = AcmTacticSense.idle().withHeadingDelta(20.0);
    m = mode(own, n, 52, new AcmVec(0, 200, 350), new AcmVec(0, 0, 1), 42, 0, 0, turning, null);
    check(m == AcmBfm.LAG, "bfm lag when target is turning in front", AcmBfm.name(m));
    m = mode(own, n, 52, new AcmVec(0, 200, 350), new AcmVec(0, 0, 1), 42, 0, 0);
    check(m != AcmBfm.LAG, "bfm lag does not fire on a straight target", AcmBfm.name(m));
    m = mode(own, n, 48, new AcmVec(0, 200, 600), new AcmVec(0, 0, 1), 56, 0, 0);
    check(m == AcmBfm.LOW_YOYO, "bfm low yo-yo to gain closure", AcmBfm.name(m));
    m = mode(own, n, 52, new AcmVec(0, 200, 150), new AcmVec(0, 0, 1), 50, 0, 0);
    check(m == AcmBfm.LEAD, "bfm lead in gun envelope", AcmBfm.name(m));
    m = mode(own, n, 46, new AcmVec(0, 200, -350), new AcmVec(0, 0, 1), 56, 0, 0);
    check(m == AcmBfm.SCISSORS, "bfm scissors on a closing tail chase", AcmBfm.name(m));
    m = mode(own, n, 46, new AcmVec(0, 200, -350), new AcmVec(0, 0, 1), 46, 0, 0);
    check(m == AcmBfm.BREAK, "bfm equal-speed trail is break not scissors", AcmBfm.name(m));
    m = mode(own, n, 45, new AcmVec(60, 200, 20), new AcmVec(0, 0, 1), 45, AcmBfm.BREAK, 20);
    check(m != AcmBfm.SCISSORS, "bfm close abeam does not start defensive scissors", AcmBfm.name(m));
    m = mode(own, n, 60, new AcmVec(0, 200, -400), new AcmVec(0, 0, 1), 45, 0, 0);
    check(m == AcmBfm.EXTEND, "bfm extend with energy advantage", AcmBfm.name(m));
    m = mode(own, n, 58, new AcmVec(0, 200, -300), new AcmVec(0, 0, -1), 50, 0, 0);
    check(m == AcmBfm.IMMELMANN, "bfm vertical reversal when fast", AcmBfm.name(m));
    m = mode(new AcmVec(0, 300, 0), n, 38, new AcmVec(0, 300, -450), new AcmVec(0, 0, -1), 50, 0, 0);
    check(m == AcmBfm.SPLIT_S, "bfm split-s when slow and high", AcmBfm.name(m));
    AcmEnergy en = AcmEnergy.fighter();
    AcmVec bandit = new AcmVec(0, 200, -300);
    AcmRelative r = AcmGeometry.relative(own, n, n.scale(50), bandit, n.scale(55), n);
    AcmSteer st = AcmBfm.steer(AcmBfm.BREAK, own, n, n.scale(50), 50, bandit, n.scale(55), r, en, 1, 200);
    double a = AcmVec.angleDeg(n, st.dir);
    check(a > 70 && a < 110 && st.throttle == en.vCorner, "break steers across at corner speed", "angle " + a);
  }

  static void tactics() {
    AcmEnergy en = AcmEnergy.fighter();
    AcmPersona per = AcmPersona.neutral(1);
    AcmVec own = new AcmVec(0, 200, 0), n = new AcmVec(0, 0, 1);
    AcmVec tgt = new AcmVec(0, 200, 300), th = new AcmVec(0, 0, 1);
    AcmRelative r = AcmGeometry.relative(own, n, n.scale(52), tgt, th.scale(38), th);
    AcmHighYoyoParams yp = new AcmHighYoyoParams();
    AcmTacticSense idle = AcmTacticSense.idle();
    check(AcmHighYoyo.canEnter(r, 52, 200, en, yp, idle, null), "yoyo enter: fast tail", "");
    AcmRelative follow = AcmGeometry.relative(own, n, n.scale(46), tgt, th.scale(46), th);
    check(!AcmHighYoyo.canEnter(follow, 46, 200, en, yp, idle, null), "yoyo skip: equal-speed trail", "");
    check(!AcmHighYoyo.canEnter(r, 24, 200, en, yp, idle, null), "yoyo skip: too slow", "");
    AcmHighYoyoState ys = new AcmHighYoyoState();
    ys.begin(0, 200, 9);
    AcmSteer ya = AcmHighYoyo.steer(own, n, tgt, th.scale(38), r, en, 52, 200, 4, ys, yp);
    check(ys.phase == AcmHighYoyoState.A && ya.label.endsWith(":a"), "yoyo starts in A", ya.label);
    AcmVec aimA = ys.aim;
    check(aimA != null && aimA.z < tgt.z && aimA.y > tgt.y, "yoyo A is behind and above", aimA.toString());
    int left = AcmHighYoyo.exitReason(r, 24, 200, en, yp, idle, ys, 10);
    check(left == AcmTacticExit.SLOW, "yoyo exits slow", AcmTacticExit.name(left));
    left = AcmHighYoyo.exitReason(r, 52, 70, en, yp, idle, ys, 10);
    check(left == AcmTacticExit.TERRAIN, "yoyo exits terrain", AcmTacticExit.name(left));
    left = AcmHighYoyo.exitReason(r, 52, 200, en, yp, idle.withTrackAge(25), ys, 10);
    check(left == AcmTacticExit.STALE, "yoyo exits stale", AcmTacticExit.name(left));
    left = AcmHighYoyo.exitReason(r, 52, 200, en, yp, idle.withInbound(true), ys, 10);
    check(left == AcmTacticExit.INBOUND, "yoyo exits inbound", AcmTacticExit.name(left));
    left = AcmHighYoyo.exitReason(r, 52, 200, en, yp, idle.withHeadingDelta(70), ys, 10);
    check(left == AcmTacticExit.REVERSE, "yoyo exits on 60+ heading change", AcmTacticExit.name(left));
    ys.phase = AcmHighYoyoState.B;
    ys.recoverHold = 10;
    AcmRelative rec = AcmGeometry.relative(own, n, n.scale(50), new AcmVec(0, 200, 300), th.scale(46), th);
    left = AcmHighYoyo.exitReason(rec, 50, 200, en, yp, idle, ys, 80);
    check(left == AcmTacticExit.RECOVER, "yoyo recover after hold", AcmTacticExit.name(left));

    AcmLagParams lp = new AcmLagParams();
    AcmVec lt = new AcmVec(0, 200, 350);
    AcmRelative lr = AcmGeometry.relative(own, n, n.scale(52), lt, th.scale(42), th);
    check(!AcmLag.canEnter(lr, 52, 200, en, lp, idle, null), "lag skip: straight target", "");
    check(AcmLag.canEnter(lr, 52, 200, en, lp, idle.withHeadingDelta(20), null), "lag enter: turning target", "");
    AcmLagState ls = new AcmLagState();
    AcmSteer lg = AcmLag.steer(own, lt, th.scale(42), lr, en, 52, 4, ls, lp);
    check(ls.active && ls.smoothAim != null && ls.smoothAim.z < lt.z && Math.abs(ls.smoothAim.y - lt.y) < 1e-6,
        "lag point is behind at target altitude", "" + ls.smoothAim);
    check(lg.label.equals("bfm:lag"), "lag label", lg.label);
    left = AcmLag.exitReason(lr, 24, 200, en, lp, idle.withHeadingDelta(20), ls, 10);
    check(left == AcmTacticExit.SLOW, "lag exits slow", AcmTacticExit.name(left));
    left = AcmLag.exitReason(lr, 52, 200, en, lp, idle.withHeadingDelta(90), ls, 10);
    check(left == AcmTacticExit.REVERSE, "lag exits on 90 deg reverse", AcmTacticExit.name(left));

    AcmScissorsParams sp = new AcmScissorsParams();
    AcmVec rear = new AcmVec(0, 200, -350);
    AcmRelative sr = AcmGeometry.relative(own, n, n.scale(46), rear, n.scale(56), n);
    check(AcmScissors.canEnter(sr, 46, 200, en, sp, idle, null), "scissors enter: closing tail", "");
    AcmRelative eq = AcmGeometry.relative(own, n, n.scale(46), rear, n.scale(46), n);
    check(!AcmScissors.canEnter(eq, 46, 200, en, sp, idle, null), "scissors skip: no closure", "");
    AcmVec rightBandit = new AcmVec(-40, 200, -350);
    int s1 = AcmScissors.pickSide(idle.withShip(2L), own, n.scale(46), rightBandit, sp);
    int s2 = AcmScissors.pickSide(idle.withShip(2L), own, n.scale(46), rightBandit, sp);
    check(s1 == 1 && s1 == s2, "scissors side is deterministic toward the bandit", "" + s1);
    int sTieA = AcmScissors.pickSide(idle.withShip(2L), own, n.scale(46), rear, sp);
    int sTieB = AcmScissors.pickSide(idle.withShip(3L), own, n.scale(46), rear, sp);
    check(sTieA != sTieB, "scissors tie-break uses ship id, not random", sTieA + "/" + sTieB);
    AcmScissorsState ss = new AcmScissorsState();
    AcmSteer sc = AcmScissors.steer(own, n, n.scale(46), rear, sr, en, 46, 0, ss, sp, idle);
    check(ss.phase == AcmScissorsState.A && ss.side != 0, "scissors starts A with a fixed side", sc.label);
    ss.latSign = 1;
    check(!AcmScissors.canReverse(sr, own, n, n.scale(46), rear, en, sp, idle, ss, 5),
        "scissors does not reverse before heading/time/crossing", "");
    AcmVec turned = AcmTactics.headingVec(ss.enterHeading + ss.side * 40.0);
    ss.lastTurnTick = 0;
    check(!AcmScissors.canReverse(sr, own, turned, n.scale(46), rear, en, sp, idle, ss, 25),
        "scissors needs a lat crossing, not just time", "");
    AcmVec crossed = new AcmVec(120, 200, -350);
    check(AcmScissors.canReverse(sr, own, turned, n.scale(46), crossed, en, sp, idle, ss, 25),
        "scissors reverses only after lat crossing and safety", "");
    ss.phase = AcmScissorsState.OBSERVE;
    ss.observeTicks = 20;
    ss.reversals = 0;
    left = AcmScissors.exitReason(sr, 46, 200, en, sp, idle, ss, 40);
    check(left == AcmTacticExit.NO_REVERSAL, "scissors exits observe without a forced second cut", AcmTacticExit.name(left));
    ss.reversals = 2;
    ss.observeTicks = 20;
    left = AcmScissors.exitReason(sr, 46, 200, en, sp, idle, ss, 40);
    check(left == AcmTacticExit.LIMIT, "scissors stops after two reversals", AcmTacticExit.name(left));
    ss = new AcmScissorsState();
    ss.begin(0, own, n, 1, 9);
    ss.overshootHold = 10;
    left = AcmScissors.exitReason(sr, 46, 200, en, sp, idle, ss, 20);
    check(left == AcmTacticExit.OVERSHOOT, "scissors overshoot is reassess not a win", AcmTacticExit.name(left));

    AcmPilotMemory mem = new AcmPilotMemory(2L, per, en);
    AcmTacticSense both = AcmTacticSense.idle().withHeadingDelta(20).withTick(4);
    int bothMode = AcmBfm.desiredMode(r, 52, 38, 200, en, per, 0, 0, false, both, mem);
    check(bothMode == AcmBfm.HIGH_YOYO, "yoyo wins over lag when both qualify", AcmBfm.name(bothMode));
    int pri = AcmBfm.desiredMode(sr, 46, 56, 200, en, per, 0, 0, false, idle, mem);
    check(pri == AcmBfm.SCISSORS, "tailed geometry picks scissors before offense", AcmBfm.name(pri));
  }

  static void hysteresis() {
    AcmBfmState st = new AcmBfmState();
    for (int t = 0; t < 200; t++) AcmBfm.decide(st, (t % 2 == 0) ? AcmBfm.LEAD : AcmBfm.PURE, t);
    check(st.switches <= 3, "hysteresis holds against flip-flop", "switches " + st.switches);
    for (int t = 200; t < 230; t++) AcmBfm.decide(st, AcmBfm.LAG, t);
    check(st.mode == AcmBfm.LAG, "hysteresis adopts a persistent change", AcmBfm.name(st.mode));
  }

  static void persona() {
    AcmPersona a = AcmPersona.generate(12345L, AcmPersona.MIXED), b = AcmPersona.generate(12345L, AcmPersona.MIXED);
    check(a.toMap().equals(b.toMap()), "persona deterministic per seed", a.toJson());
    check(AcmPersona.fromMap(a.toMap()).toMap().equals(a.toMap()), "persona toMap/fromMap round trip", "");
    check(a.toJson().contains("\"reactionTicks\":"), "persona json", "");
    Set<Integer> reacts = new HashSet<Integer>();
    double sum = 0, sq = 0, altLo = 1e9, altHi = -1e9; int right = 0, N = 300;
    double[] tierSkill = new double[3], tierReact = new double[3], tierAim = new double[3];
    int[] tierN = new int[3];
    boolean inRange = true;
    for (int i = 0; i < N; i++) {
      AcmPersona p = AcmPersona.generate(1000L + i * 31L, AcmPersona.MIXED);
      reacts.add(p.reactionTicks); sum += p.skill; sq += p.skill * p.skill;
      altLo = Math.min(altLo, p.altitudeBias); altHi = Math.max(altHi, p.altitudeBias);
      if (p.preferredTurnSide > 0) right++;
      if (p.reactionTicks < 6 || p.reactionTicks > 24) inRange = false;
      for (int t = 0; t < 3; t++) {
        AcmPersona q = AcmPersona.generate(1000L + i * 31L, t);
        tierSkill[t] += q.skill; tierReact[t] += q.reactionTicks; tierAim[t] += q.aimErrorDeg; tierN[t]++;
      }
    }
    double mean = sum / N, std = Math.sqrt(sq / N - mean * mean);
    check(reacts.size() >= 10 && std > 0.15 && altHi - altLo > 30 && right > N * 0.35 && right < N * 0.65,
        "personas vary", "reactions " + reacts.size() + " skillStd " + std + " alt " + (altHi - altLo) + " right " + right);
    check(inRange, "reaction 6..24 ticks (0.3-1.2 s)", "");
    double sr = tierSkill[0] / N, sv = tierSkill[1] / N, sa = tierSkill[2] / N;
    check(sa > sv && sv > sr && tierReact[0] / N > tierReact[2] / N + 6 && tierAim[0] > tierAim[2],
        "difficulty tiers separate", "skill " + sr + "/" + sv + "/" + sa + " react " + tierReact[0] / N + "/" + tierReact[2] / N);
  }

  static void reaction() {
    AcmReaction r = new AcmReaction(10);
    r.filter(0, 1);
    int firstNew = -1;
    for (int t = 1; t < 30; t++) { if (r.filter(t, 2) == 2 && firstNew < 0) firstNew = t; }
    check(firstNew == 11, "reaction delay holds decision for reactionTicks", "adopted at " + firstNew);
    AcmReaction f = new AcmReaction(5);
    f.filter(0, 1);
    boolean flipped = false;
    for (int t = 1; t < 60; t++) { if (f.filter(t, (t / 3) % 2 == 0 ? 2 : 3) != 1) flipped = true; }
    check(!flipped, "reaction ignores decisions that flip faster than the delay", "");
    AcmVec d = new AcmVec(0, 0, 1);
    AcmVec e1 = AcmReaction.aimError(d, 77L, 123L, 3.0), e2 = AcmReaction.aimError(d, 77L, 123L, 3.0);
    AcmVec e3 = AcmReaction.aimError(d, 77L, 163L, 3.0);
    check(e1.distance(e2) < 1e-12 && AcmVec.angleDeg(d, e1) < 3.5 && e1.distance(e3) > 1e-6,
        "aim error deterministic and bounded", "" + AcmVec.angleDeg(d, e1));
    int slow = ticksToBreak(15), quick = ticksToBreak(0);
    check(slow >= 15 && quick <= 4 && slow > quick + 10, "brain reacts after persona reactionTicks", "slow " + slow + " quick " + quick);
  }

  static int ticksToBreak(int reactionTicks) {
    AcmManeuverBrain brain = new AcmManeuverBrain();
    long id = 4242L;
    brain.setPersona(id, new AcmPersona(id, 1, 0.6, reactionTicks, 0.0, 0.5, 0.6, 0.5, 0, 0, 1, 0.0));
    for (int t = 0; t < 40; t++) {
      AcmSelf self = new AcmSelf(0, 200, 0, 0, 0, 50 / S, 0, 0, 1, 50 / S, 0, t, id, 1);
      AcmContact ahead = new AcmContact(9L, 0, 200, 150, 0, 0, 50 / S, 0, 0, 1, 0, true, true, false, t);
      brain.maneuver(self, ahead, null, NO_THREAT, null);
    }
    for (int t = 40; t < 100; t++) {
      AcmSelf self = new AcmSelf(0, 200, 0, 0, 0, 50 / S, 0, 0, 1, 50 / S, 0, t, id, 1);
      AcmContact behind = new AcmContact(9L, 0, 200, -250, 0, 0, 55 / S, 0, 0, 1, 0, true, true, false, t);
      AcmCommand c = brain.maneuver(self, behind, null, NO_THREAT, null);
      if (c.mode.endsWith("break")) return t - 40;
    }
    return 999;
  }

  static void threatPass() {
    AcmManeuverBrain brain = AcmManeuverBrain.install();
    check(AcmManeuvers.get() == brain, "install sets the hook", "");
    AcmEnergy en = AcmEnergy.fighter();
    AcmSelf self = new AcmSelf(0, 200, 0, 0, 0, 50 / S, 0, 0, 1, 50 / S, 0, 10, 77L, 1);
    AcmThreatView threat = new AcmThreatView(true, 1, 0, 0, 900, 6, true, false, false);
    AcmCommand prop = new AcmCommand(1, 0, 0, 58 / S, true, 99L, 2, "a1:notch");
    AcmContact tgt = new AcmContact(9L, 0, 200, 800, 0, 0, -50 / S, 0, 0, -1, 0, true, true, false, 10);
    AcmCommand c = brain.maneuver(self, tgt, null, threat, prop);
    double ang = AcmVec.angleDeg(new AcmVec(0, 0, 1), new AcmVec(c.dx, c.dy, c.dz));
    check(ang <= en.maxTurnRateDeg(50) + 1e-6 && ang > 1 && c.dx > 0, "threat: follow proposed within turn limit", "turn " + ang);
    check("a1:notch".equals(c.mode) && c.fire && c.fireTarget == 99L && c.decoy == 2, "threat: proposed mode/fire/decoy kept", c.mode);
    check(c.speed <= 58.0 / S + 1e-9 && c.speed > 40.0 / S, "threat: speed energy-limited (blocks/tick out)", "" + c.speed);
    AcmManeuvers.set(null);
  }

  // ---------------- duel simulator (tools/ai/acm/AcmDuelSim.java, shared with acm_train_offline.py) ----------------
  static void duels() {
    int n = 40, wins = 0, losses = 0, ties = 0, crashA = 0, crashB = 0;
    long czA = 0, czB = 0, ticks = 0; double spdA = 0, spdB = 0; long spdN = 0;
    double minSpdA = 1e9;
    for (int seed = 0; seed < n; seed++) {
      DuelResult r = AcmDuelSim.duel(seed, null, false, null, false);
      czA += r.czA; czB += r.czB; ticks += r.ticks;
      spdA += r.spdA; spdB += r.spdB; spdN += r.spdN;
      minSpdA = Math.min(minSpdA, r.minSpdA);
      crashA += r.crashA; crashB += r.crashB;
      if (r.czA > r.czB) wins++; else if (r.czA < r.czB) losses++; else ties++;
    }
    System.out.println("duel acm-vs-pure: wins " + wins + " losses " + losses + " ties " + ties
        + " czShareAcm " + (double) czA / ticks + " czSharePure " + (double) czB / ticks
        + " avgSpeedAcm " + spdA / spdN + " avgSpeedPure " + spdB / spdN + " minSpeedAcm " + minSpdA
        + " crashAcm " + crashA + " crashPure " + crashB);
    check(wins >= 0.6 * n, "ACM brain beats pure pursuit in control-zone time (>=60% of duels)", wins + "/" + n);
    check(czA > czB * 1.5, "ACM control-zone share >= 1.5x baseline", czA + " vs " + czB);
    check(crashA == 0, "ACM never flies into the ground", "" + crashA);
  }

  static void twoShip() {
    AcmManeuverBrain brain = new AcmManeuverBrain();
    SimCraft a1 = new SimCraft(20L, 1, new AcmVec(-160, 240, 0), new AcmVec(0, 0, 1), 52);
    SimCraft a2 = new SimCraft(21L, 1, new AcmVec(160, 240, 0), new AcmVec(0, 0, 1), 52);
    SimCraft b = new SimCraft(9L, 2, new AcmVec(0, 250, 4200), new AcmVec(0, 0, -1), 50);
    double hdSum = 0; int hdN = 0, same = 0, support = 0, wvrBoth = 0; double minSep = 1e9;
    for (int t = 0; t < 900; t++) {
      List<AcmContact> cs = new ArrayList<AcmContact>();
      cs.add(b.contact(t));
      AcmCommand c1 = brain.maneuver(a1.self(t), b.contact(t), cs, NO_THREAT, a1.pursuit(b, 52, t));
      AcmCommand c2 = brain.maneuver(a2.self(t), b.contact(t), cs, NO_THREAT, a2.pursuit(b, 52, t));
      SimCraft prey = a1.pos.distance(b.pos) < a2.pos.distance(b.pos) ? a1 : a2;
      AcmCommand cb = b.pursuit(prey, 58, t);
      a1.step(new AcmVec(c1.dx, c1.dy, c1.dz), c1.speed);
      a2.step(new AcmVec(c2.dx, c2.dy, c2.dz), c2.speed);
      b.step(new AcmVec(cb.dx, cb.dy, cb.dz), cb.speed);
      double hd = AcmVec.angleDeg(a1.nose.horizontal(), a2.nose.horizontal());
      double sep = a1.pos.distance(a2.pos);
      minSep = Math.min(minSep, sep);
      if (a1.pos.distance(b.pos) > 1300 && a2.pos.distance(b.pos) > 1300) { hdSum += hd; hdN++; }
      if (sep < 60 && hd < 8) same++;
      if (a1.pos.distance(b.pos) < 1100 && a2.pos.distance(b.pos) < 1100) {
        wvrBoth++;
        if (c1.mode.contains("support") != c2.mode.contains("support")) support++;
      }
    }
    double hdMean = hdN == 0 ? 0 : hdSum / hdN;
    System.out.println("two-ship: bvrHeadingDiff " + hdMean + " over " + hdN + " ticks, minSep " + minSep
        + " identicalTicks " + same + " splitRoleTicks " + support + "/" + wvrBoth);
    check(hdN > 50 && hdMean >= 30.0, "two-ship pincer: members fly different headings in BVR", "mean " + hdMean);
    check(same < 45 && minSep > 15, "two-ship: no identical tracks, no collision", "identical " + same + " minSep " + minSep);
    check(wvrBoth == 0 || support > 0, "two-ship: engaged/supporting roles split in WVR", support + "/" + wvrBoth);
  }

  static AcmPairCue pairCue(long a, long b, AcmVec ap, AcmVec bp, AcmVec an, AcmVec bn, double as, double bs,
      AcmVec tp, AcmVec tv, AcmVec th, long tick, boolean ident) {
    AcmPairCue c = new AcmPairCue();
    c.tick = tick;
    c.selfId = a;
    c.mateId = b;
    c.selfPos = ap;
    c.matePos = bp;
    c.selfNose = an;
    c.mateNose = bn;
    c.selfSpeed = as;
    c.mateSpeed = bs;
    c.selfVel = an.scale(as);
    c.mateVel = bn.scale(bs);
    c.selfAgl = 200;
    c.mateAgl = 200;
    c.mateTick = tick;
    c.tgtId = 9;
    c.tgtPos = tp;
    c.tgtVel = tv;
    c.tgtHead = th;
    c.tgtSeen = tick;
    c.identified = ident;
    return c;
  }

  static void pairTactics() {
    AcmEnergy en = AcmEnergy.fighter();
    AcmPairParams p = AcmPairParams.forEnergy(en);
    AcmVec north = new AcmVec(0, 0, 1);
    AcmVec a = new AcmVec(-125, 200, 0);
    AcmVec b = new AcmVec(125, 200, 0);
    AcmVec e = new AcmVec(0, 200, 1800);
    AcmVec mid = AcmPairGeom.mid(a, b);
    AcmVec axis = AcmPairGeom.freezeAxis(mid, e);
    check(axis.z > 0.9, "pair axis toward target", "" + axis.z);
    long left = AcmPairGeom.pickLeft(1, a, 2, b, mid, axis);
    check(left == 1L, "pair left is west aircraft", "" + left);
    long left2 = AcmPairGeom.pickLeft(1, a, 2, b, mid, axis);
    check(left2 == left, "pair left frozen when target yaws", "" + left2);
    AcmPairCue ca = pairCue(1, 2, a, b, north, north, 52, 52, e, new AcmVec(0, 0, -50), north, 0, true);
    check(AcmBracket.canEnter(ca, p, en), "bracket enter: 2v1 ahead", "");
    ca.identified = false;
    check(!AcmBracket.canEnter(ca, p, en), "bracket skip: unidentified track", "");
    ca.identified = true;
    ca.inbound = true;
    check(!AcmBracket.canEnter(ca, p, en), "bracket skip: inbound", "");
    check(!AcmPairGeom.tailed(a, north, e, new AcmVec(0, 0, -50), 45, 30, 8),
        "nose-on bandit is not a lock warning", "");

    AcmPairDesk desk = new AcmPairDesk();
    AcmPairCue a0 = pairCue(1, 2, a, b, north, north, 52, 52, e, new AcmVec(0, 0, -50), north, 0, true);
    AcmPairCue b0 = pairCue(2, 1, b, a, north, north, 52, 52, e, new AcmVec(0, 0, -50), north, 0, true);
    AcmPairSession s1 = desk.observe(a0, p, en);
    check(s1 != null && s1.phase == AcmPairSession.PHASE_CONFIRM && s1.leftId == 1L,
        "pair confirm starts with frozen left", s1 == null ? "null" : (s1.phase + "/" + s1.leftId));
    AcmPairSession s2 = desk.observe(b0, p, en);
    check(s2 != null && s2.bothConfirmed() && s2.flying() && s2.kind == AcmPairSession.KIND_BRACKET,
        "pair both confirm then fly", s2 == null ? "null" : (s2.phase + "/" + s2.kind));
    AcmSteer stL = desk.steer(s2, a0, p, en);
    AcmSteer stR = desk.steer(s2, b0, p, en);
    double hd = AcmTactics.wrapDelta(AcmTactics.headingDeg(stL.dir), AcmTactics.headingDeg(stR.dir));
    if (hd < 0) hd = -hd;
    check(hd >= 40.0, "pair spread headings differ", "" + hd);
    check(stL.label.contains("spread") && stR.label.contains("spread"), "pair spread labels", stL.label);

    AcmPairDesk one = new AcmPairDesk();
    AcmPairCue only = pairCue(1, 2, a, b, north, north, 52, 52, e, new AcmVec(0, 0, -50), north, 0, true);
    one.observe(only, p, en);
    AcmPairCue late = pairCue(1, 2, a, b, north, north, 52, 52, e, new AcmVec(0, 0, -50), north, 21, true);
    AcmPairSession gone = one.observe(late, p, en);
    check(gone == null || !gone.flying(), "pair confirm timeout cancels", gone == null ? "null" : "" + gone.phase);

    AcmCommand fire = new AcmCommand(0, 0, 1, 52 / S, true, 9, 0, "gun");
    a0.selfWeapon = true;
    boolean atk = desk.allowFire(s2, a0, fire, p, 4);
    boolean atk2 = desk.allowFire(s2, a0, fire, p, 5);
    b0.selfId = 2;
    boolean sup = desk.allowFire(s2, b0, fire, p, 50);
    check(atk && !atk2, "pair salvo throttle", atk + "/" + atk2);
    check(!sup, "pair support cannot steal fire", "" + sup);

    s2.attackerId = 1;
    s2.supportId = 2;
    s2.handoffReq = false;
    s2.roleHoldUntil = 0;
    a0.tick = 50;
    a0.tgtSeen = 50;
    a0.mateTick = 50;
    a0.inbound = true;
    a0.mateInbound = false;
    a0.identified = true;
    b0.tick = 50;
    b0.tgtSeen = 50;
    b0.mateTick = 50;
    b0.inbound = false;
    b0.mateInbound = true;
    b0.selfWeapon = true;
    b0.identified = true;
    desk.observe(a0, p, en);
    AcmPairSession after = desk.observe(b0, p, en);
    check(after != null && after.attackerId == 2L, "pair handoff to safe support",
        after == null ? "null" : "" + after.attackerId);

    AcmVec d = new AcmVec(0, 200, 0);
    AcmVec sPos = new AcmVec(600, 200, 0);
    AcmVec bandit = new AcmVec(0, 200, -450);
    AcmVec ev = new AcmVec(0, 0, 55);
    AcmPairCue sd = pairCue(3, 4, d, sPos, north, north, 50, 52, bandit, ev, north, 0, true);
    check(AcmSandwich.canEnter(sd, p, en), "sandwich enter: tail chase", "");
    check(AcmSandwich.pickDefended(sd, p) == 3L, "sandwich D is the tailed aircraft",
        "" + AcmSandwich.pickDefended(sd, p));
    sd.inbound = false;
    AcmPairDesk sw = new AcmPairDesk();
    AcmPairCue ss = pairCue(4, 3, sPos, d, north, north, 52, 50, bandit, ev, north, 0, true);
    AcmPairSession w1 = sw.observe(sd, p, en);
    AcmPairSession w2 = sw.observe(ss, p, en);
    check(w2 != null && w2.kind == AcmPairSession.KIND_SANDWICH && w2.flying() && w2.defendId == 3L,
        "sandwich roles after confirm", w2 == null ? "null" : (w2.kind + "/" + w2.defendId));

    AcmVec onRay = new AcmVec(300, 200, -225);
    check(AcmPairGeom.friendOnShot(sPos, bandit, onRay, north.scale(50), 80, 1),
        "sandwich corridor blocks friend on shot", "");
    check(!AcmPairGeom.friendOnShot(sPos, bandit, new AcmVec(400, 200, 200), north.scale(50), 80, 1),
        "sandwich corridor clear when friend is off line", "");

    desk.drop(1);
    check(desk.sessionOf(2) == null, "pair drop mate cancels session", "");
  }
}

'''


def run_java(overrides=None) -> subprocess.CompletedProcess:
    overrides = overrides or {}
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        src = root / 'src'
        out = root / 'out'
        out.mkdir()
        sources = []
        for name in CONTRACT:
            path = src / 'com/yourname/radaraddon/ai/acm' / (name + '.java')
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text((CONTRACT_DIR / (name + '.java')).read_text(encoding='utf-8'), encoding='utf-8')
            sources.append(path)
        for path in REAL:
            text = overrides.get(path.name, path.read_text(encoding='utf-8'))
            copy = src / 'com/yourname/radaraddon/ai/acm/maneuver' / path.name
            copy.parent.mkdir(parents=True, exist_ok=True)
            copy.write_text(text, encoding='utf-8')
            sources.append(copy)
        for rel in ('ai/acm/train/AcmRoundResult.java',):
            copy = src / 'com/yourname/radaraddon' / rel
            copy.parent.mkdir(parents=True, exist_ok=True)
            copy.write_text((ROOT / 'src/main/java/com/yourname/radaraddon' / rel).read_text(encoding='utf-8'), encoding='utf-8')
            sources.append(copy)
        sim = src / 'AcmDuelSim.java'
        sim.write_text((ROOT / 'tools/ai/acm/AcmDuelSim.java').read_text(encoding='utf-8'), encoding='utf-8')
        sources.append(sim)
        harness = src / 'AcmA3A4Harness.java'
        harness.write_text(HARNESS, encoding='utf-8')
        sources.append(harness)
        javac = [tool('javac'), '--release', '17', '-encoding', 'UTF-8', '-d', str(out), *[str(p) for p in sources]]
        compiled = subprocess.run(javac, capture_output=True, text=True)
        if compiled.returncode != 0:
            return compiled
        nested = sorted(p.name for p in (out / 'com/yourname/radaraddon/ai/acm/maneuver').glob('*.class') if '$' in p.name)
        if nested:
            return subprocess.CompletedProcess(javac, 1, 'FAIL nested classes ' + ' '.join(nested), '')
        return subprocess.run([tool('java'), '-cp', str(out), 'AcmA3A4Harness'], capture_output=True, text=True)


def expect_ok(result: subprocess.CompletedProcess):
    if result.returncode != 0 or 'PASS all' not in result.stdout:
        raise SystemExit(result.stdout + result.stderr)
    print(result.stdout.strip())


def expect_fail(result: subprocess.CompletedProcess, label: str):
    text = result.stdout + result.stderr
    if result.returncode == 0 or ('FAIL ' + label) not in text:
        raise SystemExit(f'demo did not fail {label}\n{text}')
    print(f'demo fail {label}')


def patched(name: str, old: str, new: str) -> dict:
    text = (PKG / name).read_text(encoding='utf-8')
    if old not in text:
        raise SystemExit(f'demo patch did not match in {name}: {old}')
    return {name: text.replace(old, new, 1)}


def source_contracts():
    if not REAL:
        raise SystemExit('no maneuver sources found')
    for name in CONTRACT:
        if (PKG / (name + '.java')).exists():
            raise SystemExit(f'{name} must not live in the maneuver package (owned by the A1/A2 branch)')
    for path in REAL:
        text = path.read_text(encoding='utf-8')
        if 'net.minecraft' in text or 'org.valkyrienskies' in text:
            raise SystemExit(f'{path.name} must stay pure (no Minecraft/VS types)')
        if re.search(r'\bswitch\s*\(', text):
            raise SystemExit(f'{path.name}: use if/else instead of switch (no synthetic classes)')
        if re.search(r'\)\s*->|\w\s*->', text) or re.search(r'new\s+\w+\s*\([^)]*\)\s*\{', text):
            raise SystemExit(f'{path.name}: no lambdas/anonymous classes')
    pilot = ROOT / 'src/main/java/com/yourname/radaraddon/ai/FighterAirPilot.java'
    if 'acm.maneuver' in pilot.read_text(encoding='utf-8'):
        raise SystemExit('FighterAirPilot must not import the maneuver brain (it is wired through AcmPilot)')
    adapter = (CONTRACT_DIR / 'AcmPilot.java').read_text(encoding='utf-8')
    if 'AcmManeuverBrain.install()' not in adapter:
        raise SystemExit('AcmPilot must install the maneuver brain')
    for name in CONTRACT:
        if not (CONTRACT_DIR / (name + '.java')).exists():
            raise SystemExit(f'real contract class {name} missing from ai/acm')
    print('source contracts ok')


def main():
    source_contracts()
    expect_ok(run_java())
    expect_fail(run_java(patched('AcmEnergy.java', 'double bleed = inducedK * turn * turn;',
                                 'double bleed = 0.0 * turn * turn;')),
                'energy bleed in sustained hard turn')
    hyst = patched('AcmBfm.java', 'public static int MIN_HOLD_TICKS = 12;', 'public static int MIN_HOLD_TICKS = 0;')
    hyst['AcmBfm.java'] = hyst['AcmBfm.java'].replace('public static int CONFIRM_TICKS = 3;',
                                                      'public static int CONFIRM_TICKS = 1;', 1)
    expect_fail(run_java(hyst), 'hysteresis holds against flip-flop')
    expect_fail(run_java(patched('AcmFlight.java', 'return isLeader ? s : -s;', 'return 1;')),
                'two-ship pincer: members fly different headings in BVR')
    expect_fail(run_java(patched('AcmReaction.java', 'if (tick - pendingSince >= delayTicks) {', 'if (true) {')),
                'reaction delay holds decision for reactionTicks')
    print('PASS test_acm_a3a4')


if __name__ == '__main__':
    main()
