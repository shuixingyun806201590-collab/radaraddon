"""PL-008 A3+A4: compile the real ACM maneuver classes against test-only contract stubs and check
energy, geometry, BFM selection, hysteresis, personas, reaction delay, threat pass-through,
a point-mass duel simulator against a naive pure-pursuit baseline, and two-ship deconfliction.
Mutation demos (energy bleed off, hysteresis off, same split side, reaction off) must fail.

The contract types (AcmSelf/AcmContact/AcmThreatView/AcmCommand/AcmManeuverHook/AcmManeuvers)
belong to the parallel A1/A2 branch; the stubs below only exist inside the temp build dir.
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
CONTRACT = ['AcmSelf', 'AcmContact', 'AcmThreatView', 'AcmCommand', 'AcmManeuverHook', 'AcmManeuvers']

STUBS = {
    'com/yourname/radaraddon/ai/acm/AcmSelf.java': '''
package com.yourname.radaraddon.ai.acm;
public final class AcmSelf {
  public final double x, y, z, vx, vy, vz, nx, ny, nz, speed, groundY;
  public final long tick, shipId; public final int team;
  public AcmSelf(double x, double y, double z, double vx, double vy, double vz, double nx, double ny, double nz,
                 double speed, double groundY, long tick, long shipId, int team) {
    this.x=x; this.y=y; this.z=z; this.vx=vx; this.vy=vy; this.vz=vz; this.nx=nx; this.ny=ny; this.nz=nz;
    this.speed=speed; this.groundY=groundY; this.tick=tick; this.shipId=shipId; this.team=team; }
}
''',
    'com/yourname/radaraddon/ai/acm/AcmContact.java': '''
package com.yourname.radaraddon.ai.acm;
public final class AcmContact {
  public final long shipId; public final double x, y, z, vx, vy, vz, nx, ny, nz, uncertainty;
  public final boolean visual, radarTrack, datalink; public final long lastSeenTick;
  public AcmContact(long shipId, double x, double y, double z, double vx, double vy, double vz,
                    double nx, double ny, double nz, double uncertainty, boolean visual, boolean radarTrack,
                    boolean datalink, long lastSeenTick) {
    this.shipId=shipId; this.x=x; this.y=y; this.z=z; this.vx=vx; this.vy=vy; this.vz=vz; this.nx=nx; this.ny=ny;
    this.nz=nz; this.uncertainty=uncertainty; this.visual=visual; this.radarTrack=radarTrack; this.datalink=datalink;
    this.lastSeenTick=lastSeenTick; }
}
''',
    'com/yourname/radaraddon/ai/acm/AcmThreatView.java': '''
package com.yourname.radaraddon.ai.acm;
public final class AcmThreatView {
  public final boolean present; public final double bearingX, bearingY, bearingZ, range, timeToGo;
  public final boolean radarGuided, terminal, visual;
  public AcmThreatView(boolean present, double bearingX, double bearingY, double bearingZ, double range,
                       double timeToGo, boolean radarGuided, boolean terminal, boolean visual) {
    this.present=present; this.bearingX=bearingX; this.bearingY=bearingY; this.bearingZ=bearingZ; this.range=range;
    this.timeToGo=timeToGo; this.radarGuided=radarGuided; this.terminal=terminal; this.visual=visual; }
}
''',
    'com/yourname/radaraddon/ai/acm/AcmCommand.java': '''
package com.yourname.radaraddon.ai.acm;
public final class AcmCommand {
  public final double dx, dy, dz, speed; public final boolean fire; public final long fireTarget;
  public final int decoy; public final String mode;
  public AcmCommand(double dx, double dy, double dz, double speed, boolean fire, long fireTarget, int decoy,
                    String mode) {
    this.dx=dx; this.dy=dy; this.dz=dz; this.speed=speed; this.fire=fire; this.fireTarget=fireTarget;
    this.decoy=decoy; this.mode=mode; }
}
''',
    'com/yourname/radaraddon/ai/acm/AcmManeuverHook.java': '''
package com.yourname.radaraddon.ai.acm;
public interface AcmManeuverHook {
  AcmCommand maneuver(AcmSelf self, AcmContact target, java.util.List<AcmContact> contacts, AcmThreatView threat,
                      AcmCommand proposed);
}
''',
    'com/yourname/radaraddon/ai/acm/AcmManeuvers.java': '''
package com.yourname.radaraddon.ai.acm;
public final class AcmManeuvers {
  private static volatile AcmManeuverHook hook;
  private AcmManeuvers() {}
  public static void set(AcmManeuverHook h) { hook = h; }
  public static AcmManeuverHook get() { return hook; }
}
''',
}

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
  static final AcmThreatView NO_THREAT = new AcmThreatView(false, 0, 0, 0, 0, 0, false, false, false);

  static void check(boolean ok, String label, String detail) {
    System.out.println((ok ? "ok   " : "FAIL ") + label + " :: " + detail);
    if (!ok) failures++;
  }

  public static void main(String[] args) {
    energy();
    geometry();
    bfmCases();
    hysteresis();
    persona();
    reaction();
    threatPass();
    duels();
    twoShip();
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
    AcmEnergy en = AcmEnergy.fighter();
    AcmRelative r = AcmGeometry.relative(own, nose, nose.scale(v), tgt, th.scale(hv), th);
    return AcmBfm.desiredMode(r, v, hv, own.y, en, AcmPersona.neutral(1), cur, age, false);
  }

  static void bfmCases() {
    AcmVec own = new AcmVec(0, 200, 0), n = new AcmVec(0, 0, 1);
    int m;
    m = mode(own, n, 50, new AcmVec(0, 200, -300), new AcmVec(0, 0, 1), 55, 0, 0);
    check(m == AcmBfm.BREAK, "bfm break: bandit in rear quarter within range", AcmBfm.name(m));
    m = mode(own, n, 50, new AcmVec(0, 200, -900), new AcmVec(0, 0, 1), 55, 0, 0);
    check(m != AcmBfm.BREAK, "bfm no break when bandit is far", AcmBfm.name(m));
    m = mode(own, n, 55, new AcmVec(80, 200, 90), new AcmVec(1, 0, 0), 40, 0, 0);
    check(m == AcmBfm.HIGH_YOYO, "bfm high yo-yo on imminent overshoot", AcmBfm.name(m));
    m = mode(own, n, 58, new AcmVec(30, 200, 380), new AcmVec(0, 0, 1), 30, 0, 0);
    check(m == AcmBfm.LAG, "bfm lag when closure too high", AcmBfm.name(m));
    m = mode(own, n, 48, new AcmVec(0, 200, 600), new AcmVec(0, 0, 1), 56, 0, 0);
    check(m == AcmBfm.LOW_YOYO, "bfm low yo-yo to gain closure", AcmBfm.name(m));
    m = mode(own, n, 52, new AcmVec(0, 200, 150), new AcmVec(0, 0, 1), 50, 0, 0);
    check(m == AcmBfm.LEAD, "bfm lead in gun envelope", AcmBfm.name(m));
    m = mode(own, n, 45, new AcmVec(60, 200, 20), new AcmVec(0, 0, 1), 45, AcmBfm.BREAK, 20);
    check(m == AcmBfm.SCISSORS, "bfm scissors after overshoot side by side", AcmBfm.name(m));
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
      AcmSelf self = new AcmSelf(0, 200, 0, 0, 0, 50, 0, 0, 1, 50, 0, t, id, 1);
      AcmContact ahead = new AcmContact(9L, 0, 200, 150, 0, 0, 50, 0, 0, 1, 0, true, true, false, t);
      brain.maneuver(self, ahead, null, NO_THREAT, null);
    }
    for (int t = 40; t < 100; t++) {
      AcmSelf self = new AcmSelf(0, 200, 0, 0, 0, 50, 0, 0, 1, 50, 0, t, id, 1);
      AcmContact behind = new AcmContact(9L, 0, 200, -250, 0, 0, 55, 0, 0, 1, 0, true, true, false, t);
      AcmCommand c = brain.maneuver(self, behind, null, NO_THREAT, null);
      if (c.mode.endsWith("break")) return t - 40;
    }
    return 999;
  }

  static void threatPass() {
    AcmManeuverBrain brain = AcmManeuverBrain.install();
    check(AcmManeuvers.get() == brain, "install sets the hook", "");
    AcmEnergy en = AcmEnergy.fighter();
    AcmSelf self = new AcmSelf(0, 200, 0, 0, 0, 50, 0, 0, 1, 50, 0, 10, 77L, 1);
    AcmThreatView threat = new AcmThreatView(true, 1, 0, 0, 900, 6, true, false, false);
    AcmCommand prop = new AcmCommand(1, 0, 0, 58, true, 99L, 2, "a1:notch");
    AcmContact tgt = new AcmContact(9L, 0, 200, 800, 0, 0, -50, 0, 0, -1, 0, true, true, false, 10);
    AcmCommand c = brain.maneuver(self, tgt, null, threat, prop);
    double ang = AcmVec.angleDeg(new AcmVec(0, 0, 1), new AcmVec(c.dx, c.dy, c.dz));
    check(ang <= en.maxTurnRateDeg(50) + 1e-6 && ang > 1 && c.dx > 0, "threat: follow proposed within turn limit", "turn " + ang);
    check("a1:notch".equals(c.mode) && c.fire && c.fireTarget == 99L && c.decoy == 2, "threat: proposed mode/fire/decoy kept", c.mode);
    check(c.speed <= 58.0 && c.speed > 40.0, "threat: speed energy-limited", "" + c.speed);
    AcmManeuvers.set(null);
  }

  // ---------------- duel simulator ----------------
  static double czRange = 300;

  static void duels() {
    int n = 40, wins = 0, losses = 0, ties = 0, crashA = 0, crashB = 0;
    long czA = 0, czB = 0, ticks = 0; double spdA = 0, spdB = 0; long spdN = 0;
    double minSpdA = 1e9;
    for (int seed = 0; seed < n; seed++) {
      Random rnd = new Random(seed * 7919L + 13L);
      AcmManeuverBrain brain = new AcmManeuverBrain();
      double alt = 220 + rnd.nextDouble() * 80;
      SimCraft a = new SimCraft(1000L + seed * 7L, 1, new AcmVec(0, alt, 0), new AcmVec(0, 0, 1).rotateY(rnd.nextDouble() * 360), 50);
      double brg = rnd.nextDouble() * 360, dist = 600 + rnd.nextDouble() * 900;
      AcmVec bp = new AcmVec(0, 220 + rnd.nextDouble() * 80, 0).add(new AcmVec(0, 0, dist).rotateY(brg));
      SimCraft b = new SimCraft(5L, 2, bp, new AcmVec(0, 0, 1).rotateY(rnd.nextDouble() * 360), 50);
      int ca = 0, cb = 0;
      for (int t = 0; t < 1200; t++) {
        AcmCommand cmd = brain.maneuver(a.self(t), b.contact(t), null, NO_THREAT, a.pursuit(b, 52, t));
        AcmCommand base = b.pursuit(a, 58, t);
        a.step(new AcmVec(cmd.dx, cmd.dy, cmd.dz), cmd.speed);
        b.step(new AcmVec(base.dx, base.dy, base.dz), base.speed);
        if (AcmGeometry.inControlZone(a.pos, a.nose, b.pos, b.nose)) ca++;
        if (AcmGeometry.inControlZone(b.pos, b.nose, a.pos, a.nose)) cb++;
        spdA += a.st.speed; spdB += b.st.speed; spdN++;
        minSpdA = Math.min(minSpdA, a.st.speed);
        ticks++;
        if (a.pos.y < 2) { crashA++; break; }
        if (b.pos.y < 2) { crashB++; break; }
      }
      czA += ca; czB += cb;
      if (ca > cb) wins++; else if (ca < cb) losses++; else ties++;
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
}

final class SimCraft {
  final long id; final int team; AcmVec pos; AcmVec nose; final AcmEnergy en = AcmEnergy.fighter(); final AcmEnergyState st;

  SimCraft(long id, int team, AcmVec pos, AcmVec nose, double speed) {
    this.id = id; this.team = team; this.pos = pos; this.nose = nose.norm(); this.st = new AcmEnergyState(speed);
  }

  AcmSelf self(long t) {
    AcmVec v = nose.scale(st.speed);
    return new AcmSelf(pos.x, pos.y, pos.z, v.x, v.y, v.z, nose.x, nose.y, nose.z, st.speed, 0.0, t, id, team);
  }

  AcmContact contact(long t) {
    AcmVec v = nose.scale(st.speed);
    return new AcmContact(id, pos.x, pos.y, pos.z, v.x, v.y, v.z, nose.x, nose.y, nose.z, 0.0, true, true, false, t);
  }

  /** Naive baseline: point the nose straight at the target, constant throttle. */
  AcmCommand pursuit(SimCraft other, double speed, long t) {
    AcmVec d = other.pos.sub(pos).norm(nose);
    return new AcmCommand(d.x, d.y, d.z, speed, false, 0L, 0, "pure");
  }

  /** Point-mass physics: TAOV turns at the energy-limited rate, energy model sets speed. */
  void step(AcmVec dir, double throttle) {
    double maxT = en.maxTurnRateDeg(st.speed);
    AcmVec next = AcmGeometry.rotateToward(nose, en.limitPitch(dir, st.speed), maxT, null);
    double turn = AcmVec.angleDeg(nose, next);
    double climb = next.y * st.speed / 20.0;
    en.step(st, turn, climb, 1.0, throttle);
    nose = next;
    pos = pos.addScaled(nose, st.speed / 20.0);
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
        for rel, text in STUBS.items():
            path = src / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding='utf-8')
            sources.append(path)
        for path in REAL:
            text = overrides.get(path.name, path.read_text(encoding='utf-8'))
            copy = src / 'com/yourname/radaraddon/ai/acm/maneuver' / path.name
            copy.parent.mkdir(parents=True, exist_ok=True)
            copy.write_text(text, encoding='utf-8')
            sources.append(copy)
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
        raise SystemExit('FighterAirPilot must not be wired to the maneuver brain in A3/A4')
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
