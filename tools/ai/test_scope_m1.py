"""SCOPE-M1 (docs/ai/tasks/2026-11-18-scope-m1-abrams-gps.md, acceptance 4.1): offline tests of the M1 sight's pure rules.

Compiles the REAL pure classes (crew/CrewLaser, CrewLaseResult, CrewLeadTracker, CrewScopePick, CrewGunOptics,
CrewAmmoRules, crew/client/ScopeKeyRules, ScopeM1Keys, cannon/ScopeAloneRules; no Minecraft types) with a Java test main.
  (default)  : run the checks on the working tree -> all must pass
  --mutate   : apply each source mutation to a copy, recompile, run -> every mutation must be KILLED
  --only=NAME: just the mutation(s) whose name contains NAME (shows the failing checks = regression demo)
Offline harness only: "harness passes", never "game verified".
"""
import os
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SRC = os.path.join(ROOT, "src", "main", "java")
BASE = os.path.join("com", "yourname", "radaraddon")
REAL = [os.path.join(BASE, "crew", n) for n in ("CrewLaser.java", "CrewLaseResult.java", "CrewLeadTracker.java", "CrewScopePick.java",
                                                "CrewGunOptics.java", "CrewAmmoRules.java")] + \
       [os.path.join(BASE, "crew", "client", n) for n in ("ScopeKeyRules.java", "ScopeM1Keys.java", "CrewSevenSeg.java", "CrewM1Reticle.java")] + \
       [os.path.join(BASE, "cannon", "ScopeAloneRules.java")]

HARNESS = r'''
import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.crew.client.*;
import com.yourname.radaraddon.cannon.ScopeAloneRules;
import java.util.*;

public class ScopeM1Checks {
  static int pass, fail;
  static void ok(boolean c, String m){ if(c) pass++; else { fail++; System.out.println("FAIL " + m); } }
  static double len(double[] v){ return Math.sqrt(v[0]*v[0]+v[1]*v[1]+v[2]*v[2]); }
  static final double NaN = Double.NaN;

  public static void main(String[] a){
    // ---- 4.1 #1 CrewLaserTest (review B1, MC scale; maxRange 510)
    CrewLaseResult r = CrewLaser.evaluate(new double[]{212, 212, 213, 340, NaN}, 510, false);
    ok(r.status() == CrewLaser.OK && r.returns() == 2 && r.multi() && r.range() == 212, "1: first return 212, two returns, multi " + r);
    r = CrewLaser.evaluate(new double[]{212, 212, 213, 340, NaN}, 510, true);
    ok(r.status() == CrewLaser.OK && r.range() == 340, "1: last return 340 " + r);
    ok(CrewLaser.evaluate(new double[]{15}, 510, false).status() == CrewLaser.INVALID, "1: 15 m -> INVALID");
    ok(CrewLaser.evaluate(new double[]{800}, 510, false).status() == CrewLaser.FAR, "1: 800 m -> FAR");
    ok(CrewLaser.evaluate(new double[]{2500}, 510, false).status() == CrewLaser.INVALID, "1: 2500 m (over LASE_MAX) -> INVALID");
    ok(CrewLaser.evaluate(new double[]{152.6}, 510, false).range() == 153, "1: 152.6 -> 153");
    ok(CrewLaser.evaluate(new double[]{NaN, NaN, NaN, NaN, NaN}, 510, false).status() == CrewLaser.INVALID, "1: no return -> INVALID");
    ok(!CrewLaser.evaluate(new double[]{300, 300, 305, 310, 319}, 510, false).multi(), "1: hits within 20 m are one return");
    // the stored range: only OK replaces it
    ok(CrewLaser.store(200, CrewLaser.evaluate(new double[]{15}, 510, false)) == 200, "1: INVALID keeps the stored range");
    ok(CrewLaser.store(200, CrewLaser.evaluate(new double[]{800}, 510, false)) == 200, "1: FAR keeps the stored range");
    ok(CrewLaser.store(200, CrewLaser.evaluate(new double[]{333}, 510, false)) == 333, "1: OK stores the reading");
    // CREW review M1: after INVALID / FAR the wheel steps from the stored range; the display falls back to it
    ok(CrewLaser.wheelBase(CrewLaser.store(300, CrewLaser.evaluate(new double[]{15}, 510, false))) == 300, "1/CREW-M1: INVALID then wheel -> base 300 (not 0)");
    ok(CrewLaser.wheelBase(CrewLaser.store(300, CrewLaser.evaluate(new double[]{900}, 510, false))) == 300, "1/CREW-M1: FAR 900 then wheel -> base 300 (not 900)");
    ok(CrewLaser.displayRange(CrewLaser.INVALID, 0, 300, true, 10, 40) == 0 && CrewLaser.displayRange(CrewLaser.INVALID, 0, 300, true, 41, 40) == 300,
        "1/CREW-M1: INVALID shows 0000 for the window, then the stored range");
    ok(CrewLaser.displayRange(CrewLaser.FAR, 900, 300, true, 10, 40) == 900 && CrewLaser.displayRange(CrewLaser.FAR, 900, 300, true, 41, 40) == 300,
        "1/CREW-M1: FAR shows the reading for the window, then the stored range");
    ok(CrewLaser.displayRange(CrewLaser.OK, 0, 333, false, 0, 40) == 333, "1/CREW-M1: a resend shows the stored range");
    // max range of the crew gun's spec (P3: 8 b/t, g -0.05, drag 0.01 quadratic, +30 deg, 200 ticks) - review B1 ~510
    double mr = CrewLaser.maxRange(8.0, -0.05, 0.01, true, 30.0, 200);
    ok(mr > 400 && mr < 650, "1: crew gun max range ~510 (got " + mr + ")");
    System.out.println("INFO crew gun max range " + Math.round(mr));
    // spot directions: unit, ~0.5 mrad off
    double[] los = {0, 0, 1};
    for (int i = 1; i < CrewLaser.RAYS; i++) {
      double[] d = CrewLaser.spotDir(los, i);
      double ang = Math.acos(Math.min(1, d[2]));
      ok(Math.abs(len(d) - 1) < 1e-9 && Math.abs(ang - 0.0005) < 1e-6, "1: spot ray " + i + " unit, 0.5 mrad off");
    }

    // ---- 4.1 #2 CrewLeadTrackerTest (+ H4)
    CrewLeadTracker t = new CrewLeadTracker();
    for (int k = 0; k <= 20; k++) {           // 0.01 rad/s sweep about y, 20 ticks
      double ang = 0.01 * k / 20.0;
      t.add(1000 + k, new double[]{Math.sin(ang), 0, Math.cos(ang)}, null);
    }
    double[] v = t.leadVelocity(1000);
    ok(Math.abs(len(v) - 10) <= 0.2 && v[0] > 0, "2: 0.01 rad/s at 1000 m -> 10 m/s along the sweep (got " + len(v) + ")");
    CrewLeadTracker still = new CrewLeadTracker();
    for (int k = 0; k < 20; k++) still.add(k, new double[]{0, 0, 1}, null);
    ok(len(still.leadVelocity(1000)) < 1e-9, "2: still sight -> no lead");
    CrewLeadTracker few = new CrewLeadTracker();
    for (int k = 0; k < 3; k++) few.add(k, new double[]{Math.sin(0.01 * k), 0, Math.cos(0.01 * k)}, null);
    ok(len(few.leadVelocity(1000)) == 0, "2: 3 ticks of data -> no lead (not extrapolated)");
    // H4: the hull moves 10 m/s across, the sight stays on a still target 1000 m off -> world lead ~0
    CrewLeadTracker h4 = new CrewLeadTracker();
    for (int k = 0; k <= 20; k++) {
      double x = 10.0 * k / 20.0;             // hull x position (m)
      double[] d = {-x, 0, 1000};
      double n = len(d);
      h4.add(k, new double[]{d[0] / n, d[1] / n, d[2] / n}, new double[]{10, 0, 0});
    }
    ok(len(h4.leadVelocity(1000)) <= 0.2, "2/H4: own 10 m/s, sight held on a still target -> world lead ~0 (got " + len(h4.leadVelocity(1000)) + ")");
    CrewLeadTracker h4b = new CrewLeadTracker();
    for (int k = 0; k <= 20; k++) h4b.add(k, new double[]{0, 0, 1}, new double[]{10, 0, 0});
    double[] vb = h4b.leadVelocity(1000);
    ok(Math.abs(vb[0] - 10) <= 0.2 && Math.abs(vb[2]) < 1e-9, "2/H4: own 10 m/s, sight fixed -> lead = own crossing 10 m/s (got " + vb[0] + ")");
    // the lay velocity: none by hand (CREW 3.7.1 #2b), the lead by mouse
    ok(len(CrewLaser.layVelocity(true, new double[]{5, 0, 0})) == 0, "2: by hand the gun lays with no lead");
    ok(CrewLaser.layVelocity(false, new double[]{5, 0, 0})[0] == 5, "2: by mouse the lead is laid");
    ok(CrewLaser.leadOn(new double[]{1, 0, 0}) && !CrewLaser.leadOn(new double[3]), "2: lead shown only when there is one");

    // ---- 4.1 #3 CrewSevenSegTest
    int[] std = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};
    boolean all = true;
    for (int i = 0; i < 10; i++) all &= CrewSevenSeg.mask(i) == std[i];
    ok(all, "3: 0-9 masks = the standard seven-segment table");
    ok(Arrays.equals(CrewSevenSeg.masks(1850), new int[]{std[1], std[8], std[5], std[0]}), "3: 1850 -> 1 8 5 0");
    ok(Arrays.equals(CrewSevenSeg.masks(200), new int[]{std[0], std[2], std[0], std[0]}), "3: battlesight 200 -> 0 2 0 0");
    ok(CrewSevenSeg.bars(std[8], 0, 0, 18).length == 7 && CrewSevenSeg.bars(std[1], 0, 0, 18).length == 2, "3: 8 lights 7 bars, 1 lights 2");

    // ---- 4.1 #4 CrewM1ReticleTest (1280 x 720 -> D = 662)
    ok(CrewM1Reticle.diameter(720) == 662, "4: D = 662 at 720 high");
    { // user 11-19: the range box inside the lower field, clear of its edge
      int rb = CrewM1Reticle.readoutBottom(640, 360, 48);
      double rr = CrewM1Reticle.diameter(360) / 2.0, dx = 48, dy = rb - 180;
      ok(rb < 180 + rr && Math.sqrt(dx * dx + dy * dy) <= rr - CrewM1Reticle.READOUT_MARGIN + 1e-9 && rb > 180 + rr - 20 && rb < 360,
         "user 11-19: the range box's bottom corners inside the field, " + CrewM1Reticle.READOUT_MARGIN + " clear of the edge, on screen (bottom " + rb + ")"); }
    List<int[]> L = CrewM1Reticle.lines(1280, 720);
    int[] top = L.get(0), left = L.get(2);
    int side = top[2] - top[0];
    ok(Math.abs(side - 36) <= 1, "4: box side 36 +-1 px (got " + side + ")");
    double bcx = (top[0] + top[2]) / 2.0, bcy = (left[1] + left[3]) / 2.0;
    ok(Math.abs(bcx - 640) <= 0.5 && Math.abs(bcy - 360) <= 0.5, "4: box centred on the screen centre (" + bcx + ", " + bcy + ")");
    int[] sl = L.get(10), sr = L.get(11);   // the upper side lines, left and right
    ok(Math.abs((640 - sl[2]) - (sr[0] - 640)) <= 1 && Math.abs((640 - sl[0]) - (sr[2] - 640)) <= 1, "4: side lines symmetric within 1 px");
    ok(CrewM1Reticle.halfChord(1280, 720, 360) == 331 && CrewM1Reticle.halfChord(1280, 720, 0) == 0 || CrewM1Reticle.halfChord(1280, 720, 0) < 40,
        "4: the field circle: full width at the centre row, none / little at the top row");

    // ---- 4.1 #5 ScopeKindTest (by registry path)
    ok(CrewScopePick.kindOfId("cannon_scope") == CrewGunOptics.KIND_T0, "5: cannon_scope -> T0");
    ok(CrewScopePick.kindOfId("cannonscope_1") == CrewGunOptics.KIND_M1_DAY, "5: cannonscope_1 -> M1 day");
    ok(CrewScopePick.kindOfId("cannonscope_2") == CrewGunOptics.KIND_M1_TIS, "5: cannonscope_2 -> M1 thermal");
    ok(CrewScopePick.kindOfId("stone") == CrewGunOptics.KIND_NONE, "5: other -> none");

    // ---- 4.1 #7 ScopeAloneRulesTest (user Q1 forged packets; H1 anchor, H2 steer)
    ScopeAloneRules g = new ScopeAloneRules();
    UUID p = new UUID(0, 1), q = new UUID(0, 2);
    ok(g.check(p, ScopeAloneRules.FIRE, 100, false, true, false, 3) == ScopeAloneRules.NOT_OCCUPIED, "7: not occupying -> refused");
    ok(g.check(p, ScopeAloneRules.FIRE, 100, true, true, false, 25) == ScopeAloneRules.TOO_FAR, "7: 25 m from the anchor -> refused");
    ok(g.check(p, ScopeAloneRules.FIRE, 100, true, true, false, 10) == ScopeAloneRules.OK, "7: 10 m from the anchor -> fires");
    ok(g.check(q, ScopeAloneRules.FIRE, 100, true, true, false, 3) == ScopeAloneRules.OK, "7/H1: by the scope block (block 200 m from the gun) -> fires");
    ok(g.check(q, ScopeAloneRules.FIRE, 200, true, true, false, 25) == ScopeAloneRules.TOO_FAR, "7/H1: 25 m from the block -> refused");
    ok(g.check(p, ScopeAloneRules.FIRE, 101, true, true, true, 3) == ScopeAloneRules.CREW_HOLDS, "7: the crew holds the gun -> refused");
    ok(g.check(p, ScopeAloneRules.FIRE, 102, true, false, false, 3) == ScopeAloneRules.DEAD, "7: dead -> refused");
    ok(g.check(p, ScopeAloneRules.FIRE, 102, true, true, false, NaN) == ScopeAloneRules.NO_ANCHOR, "7: no anchor -> refused");
    ok(g.check(p, ScopeAloneRules.FIRE, 103, true, true, false, 3) == ScopeAloneRules.RATE, "7: second fire within 3 ticks -> refused");
    ok(g.check(p, ScopeAloneRules.FIRE, 104, true, true, false, 3) == ScopeAloneRules.OK, "7: fire on the 4th tick -> ok");
    int okSteer = 0;
    for (int i = 0; i < 4; i++) if (g.check(p, ScopeAloneRules.STEER, 300, true, true, false, 3) == ScopeAloneRules.OK) okSteer++;
    ok(okSteer == 3, "7/H2: traverse at most 3 a tick (got " + okSteer + ")");
    ok(g.check(p, ScopeAloneRules.STEER, 301, true, true, false, 30) == ScopeAloneRules.TOO_FAR, "7/H2: traverse from 30 m -> refused");
    ok(g.check(p, ScopeAloneRules.LASE, 400, true, true, false, 3) == ScopeAloneRules.OK && g.check(p, ScopeAloneRules.LASE, 405, true, true, false, 3) == ScopeAloneRules.RATE,
        "7: lase 1 per 10 ticks");
    int fired = 0;
    for (int k = 0; k < 20; k++) if (g.check(q, ScopeAloneRules.FIRE, 1000 + k, true, true, false, 3) == ScopeAloneRules.OK) fired++;
    ok(fired == 5, "7: a fire packet every tick for 20 ticks -> 5 shots (got " + fired + ")");

    // review 8.6 C1: anchors per (player, mount) - occupy F (anchor A, far away), then G from block B: F judged against A
    ScopeAloneRules c1 = new ScopeAloneRules();
    long F = 1001L, Gm = 2002L, A = 31L, Bk = 42L;
    c1.anchor(p, F, A);
    c1.anchor(p, Gm, Bk);
    ok(Long.valueOf(A).equals(c1.anchorFor(p, F)) && Long.valueOf(Bk).equals(c1.anchorFor(p, Gm)), "7/C1: each gun keeps its own anchor");
    c1.release(p, F);
    ok(c1.anchorFor(p, F) == null && Long.valueOf(Bk).equals(c1.anchorFor(p, Gm)), "7/C1: releasing F drops only F's anchor");
    ok(c1.anchorFor(q, Gm) == null, "7/C1: another player has no anchor there");
    c1.forget(p);
    ok(c1.anchorFor(p, Gm) == null, "7/C1: forget drops the player's anchors");

    // ---- 4.1 #8 ScopeKeySwallowTest (pure verdict)
    int E = 69, G = 71, T = 84;
    ok(ScopeKeyRules.swallow(true, false, E, new int[]{E, T}), "8: sight open, no screen, inventory on E = lase key -> eaten");
    ok(!ScopeKeyRules.swallow(true, false, E, new int[]{G, T}), "8: lase rebound to G -> inventory not eaten");
    ok(!ScopeKeyRules.swallow(false, false, E, new int[]{E, T}), "8: sight closed -> not eaten");
    ok(!ScopeKeyRules.swallow(true, true, E, new int[]{E, T}), "8: a screen is up -> not eaten");
    ok(!ScopeKeyRules.swallow(true, false, ScopeKeyRules.ESC, new int[]{ScopeKeyRules.ESC}) && !ScopeKeyRules.swallow(true, false, 292, new int[]{292}),
        "8: Esc / F3 never eaten");
    ScopeM1Keys k = new ScopeM1Keys();
    ok(ScopeM1Keys.has(k.step(true, false, false, false), ScopeM1Keys.LASE), "8: E down edge -> lase");
    ok(k.step(true, false, false, false) == 0, "8: E held -> no repeat");
    k.step(false, false, false, false);
    ok(ScopeM1Keys.has(k.step(true, false, false, true), ScopeM1Keys.DUMP), "8: LCtrl + E -> lead dump");
    ok(ScopeM1Keys.has(k.step(false, true, false, false), ScopeM1Keys.THERMAL), "8: T -> thermal");
    k.step(false, false, false, false);
    ok(ScopeM1Keys.has(k.step(false, true, false, true), ScopeM1Keys.POLARITY), "8: LCtrl + T -> polarity");
    k.reset(true, false, false);
    ok(k.step(true, false, false, false) == 0, "8: a key held while the sight opens does not press");

    // ---- 4.1 #8b CrewScopePickTest
    ok(CrewScopePick.choose(CrewGunOptics.KIND_M1_DAY, true) == CrewGunOptics.KIND_M1_DAY, "8b: T0 hung + modern bound -> modern");
    ok(CrewScopePick.choose(CrewGunOptics.KIND_NONE, true) == CrewGunOptics.KIND_T0 && CrewScopePick.choose(CrewGunOptics.KIND_NONE, false) == CrewGunOptics.KIND_NONE,
        "8b: T0 alone -> T0; nothing -> P3 sight");
    int[][] two = {{5, 64, 9}, {3, 70, 1}};
    int[][] rev = {{3, 70, 1}, {5, 64, 9}};
    ok(two[CrewScopePick.lowest(two)][0] == 3 && rev[CrewScopePick.lowest(rev)][0] == 3, "8b: two modern scopes -> the lowest position, either scan order");
    ok(!CrewScopePick.counts(true, true) && CrewScopePick.counts(true, false) && !CrewScopePick.counts(false, false), "8b/L3: a weapon-station (rcws) scope never counts");

    // ---- user 11-19 ("自动识别炮镜位置"): an unbound scope belongs to the mount it would auto-bind to
    // paota.nbt: scope (6,3,0), trunnion (5,2,1); a second gun's mount further off; radius 12 as the block's BIND_RADIUS
    int[] sc = {6, 3, 0};
    int[][] mm = {{12, 2, 0}, {5, 2, 1}, {6, 3, 30}};
    ok(CrewScopePick.bindTarget(sc, mm, 12) == 1, "autobind: the nearest scope mount in reach (paota's trunnion, not the farther gun)");
    ok(CrewScopePick.bindTarget(sc, new int[][]{{6, 3, 30}, {6, 3, -13}}, 12) == -1 && CrewScopePick.bindTarget(sc, new int[0][], 12) == -1
        && CrewScopePick.bindTarget(sc, new int[][]{null, {7, 3, 0}}, 12) == 1, "autobind: none in the radius cube -> -1 (nulls skipped)");
    ok(CrewScopePick.bindTarget(sc, new int[][]{{7, 3, 0}, {5, 3, 0}}, 12) == 1 && CrewScopePick.bindTarget(sc, new int[][]{{5, 3, 0}, {7, 3, 0}}, 12) == 0,
        "autobind: a tie -> the lowest position, either scan order");
    ok(CrewScopePick.bindTarget(sc, new int[][]{{14, 11, 8}}, 12) == -1 && CrewScopePick.bindTarget(sc, new int[][]{{14, 3, 0}}, 12) == 0,
        "autobind: inside the cube but beyond radius^2 + 1 -> none (as the block's own findNearestMount)");
    ok(CrewScopePick.countsUnbound(false, false, true) && !CrewScopePick.countsUnbound(true, false, true) && !CrewScopePick.countsUnbound(false, true, true)
        && !CrewScopePick.countsUnbound(false, false, false), "autobind: only an unbound, non-weapon-station scope that binds to THIS mount");

    // ---- 4.1 #8c CrewZeroRouteTest
    int[] m1 = CrewLaser.routeZero(true, 350, 200, 120, 510);
    ok(m1[0] == 350 && m1[1] == 120, "8c: M1 -> X + wheel sets the stored range, zero untouched");
    ok(CrewLaser.routeZero(true, 5, 200, 120, 510)[0] == CrewLaser.LASE_MIN && CrewLaser.routeZero(true, 9000, 200, 120, 510)[0] == 510, "8c: M1 range clamped to [LASE_MIN, maxRange]");
    int[] t0 = CrewLaser.routeZero(false, 350, 200, 120, 510);
    ok(t0[0] == 200 && t0[1] == 350, "8c: T0 -> zero set, stored range untouched");

    // ---- 4.1 #8d CrewChamberKindTest (review R2)
    ok(CrewAmmoRules.chambered(true, CrewAmmoRules.AP) == CrewAmmoRules.AP, "8d: AP loaded -> S");
    ok(CrewAmmoRules.chambered(true, CrewAmmoRules.AP) == CrewAmmoRules.AP, "8d: HE asked, not fired yet -> still S (lastShotKind is set on loading)");
    ok(CrewAmmoRules.chambered(true, CrewAmmoRules.HE) == CrewAmmoRules.HE, "8d: HE pushed in -> H");
    ok(CrewAmmoRules.chambered(false, CrewAmmoRules.HE) == CrewAmmoRules.NONE && CrewAmmoRules.chambered(true, -1) == CrewAmmoRules.NONE, "8d: empty breech / nothing yet -> no letter");

    // ---- optics kind clamp (protocol 4 field)
    CrewGunOptics o = new CrewGunOptics(true, "us_m1_gps", 10, 3, 0, 7, 1, -10, 20, 8, -0.05f, 0.01f, true, CrewGunOptics.KIND_M1_TIS, 0, 0);
    ok(o.m1() && o.thermal() && o.camSide() == 1, "optics: M1 thermal, offsets default to the right side");
    ok(new CrewGunOptics(false, "", 1, 1, 0, -1, 1, Float.NaN, Float.NaN, 4, -0.05f, 0.01f, false, CrewGunOptics.KIND_M1_DAY, 1, 0).kind() == CrewGunOptics.KIND_NONE, "optics: no scope -> kind none");
    ok(new CrewGunOptics(true, "x", 4, 2, 0, 1, 1, Float.NaN, Float.NaN, 4, -0.05f, 0.01f, false).kind() == CrewGunOptics.KIND_T0, "optics: P3S constructor -> T0");

    System.out.println("RESULT pass=" + pass + " fail=" + fail);
    if (fail > 0) System.exit(1);
  }
}
'''

MUTATIONS = [
    ("m1-no-lead", "crew/CrewLeadTracker.java", "for (int c = 0; c < 3; c++) v[c] = rate[c] * rangeM + o[c];", "for (int c = 0; c < 3; c++) v[c] = 0;"),
    ("m1-own-velocity-not-added", "crew/CrewLeadTracker.java", "v[c] = rate[c] * rangeM + o[c];", "v[c] = rate[c] * rangeM;"),
    ("m1-invalid-overwrites-range", "crew/CrewLaser.java", "return r != null && r.ok() ? r.range() : stored;", "return r != null ? r.range() : stored;"),
    ("m1-lead-by-hand", "crew/CrewLaser.java", "if (manual || leadVel == null || leadVel.length < 3) return new double[3];", "if (leadVel == null || leadVel.length < 3) return new double[3];"),
    ("m1-no-min-gate", "crew/CrewLaser.java", "if (pick < LASE_MIN) return new CrewLaseResult(INVALID, range, multi, returns);", ""),
    ("m1-far-sent", "crew/CrewLaser.java", "if (pick > cap) return new CrewLaseResult(FAR, range, multi, returns);", ""),
    ("m1-cluster-every-hit", "crew/CrewLaser.java", "if (d[i] - prev >= CLUSTER_GAP) {", "if (d[i] - prev > 0) {"),
    ("m1-extrapolate-few", "crew/CrewLeadTracker.java", "if (n < MIN_SAMPLES || !(rangeM > 0)) return new double[3];", "if (n < 2 || !(rangeM > 0)) return new double[3];"),
    ("guard-no-distance", "cannon/ScopeAloneRules.java", "if (!(distToAnchor <= RANGE)) return TOO_FAR;", ""),
    ("guard-no-crew-check", "cannon/ScopeAloneRules.java", "if (crewHolds) return CREW_HOLDS;", ""),
    ("guard-no-steer-cap", "cannon/ScopeAloneRules.java", "if (c[1] >= STEER_PER_TICK) return RATE;", ""),
    ("guard-no-fire-rate", "cannon/ScopeAloneRules.java", "if (now - t[kind] < gap && now >= t[kind]) return RATE;", ""),
    ("guard-anchor-per-player", "cannon/ScopeAloneRules.java", "return m == null ? null : m.get(mountKey);", "return m == null || m.isEmpty() ? null : m.values().iterator().next();"),
    ("wheel-from-reading", "crew/CrewLaser.java", "    public static int wheelBase(int stored) {\n        return stored;", "    public static int wheelBase(int stored) {\n        return 0;"),
    ("display-far-forever", "crew/CrewLaser.java", "if (fresh && age <= window && status == FAR) return reading;", "if (fresh && status == FAR) return reading;"),
    ("swallow-any-key", "crew/client/ScopeKeyRules.java", "for (int k : sightKeys) if (k == vanillaKey) return true;\n        return false;", "return true;"),
    ("swallow-with-screen", "crew/client/ScopeKeyRules.java", "if (!sightOpen || screenUp ||", "if (!sightOpen ||"),
    ("pick-t0-first", "crew/CrewScopePick.java", "if (modernKind == CrewGunOptics.KIND_M1_DAY || modernKind == CrewGunOptics.KIND_M1_TIS) return modernKind;\n        return t0Hung", "if (t0Hung) return CrewGunOptics.KIND_T0;\n        if (modernKind == CrewGunOptics.KIND_M1_DAY || modernKind == CrewGunOptics.KIND_M1_TIS) return modernKind;\n        return t0Hung"),
    ("pick-rcws-counts", "crew/CrewScopePick.java", "return boundToThisMount && !rcws;", "return boundToThisMount;"),
    ("zero-route-swapped", "crew/CrewLaser.java", "return m1 ? new int[]{clampRange(value, maxRange), rangeZero} : new int[]{laseRange, value};", "return new int[]{laseRange, value};"),
    ("chamber-last-asked", "crew/CrewAmmoRules.java", "return loaded && (lastShotKind == AP || lastShotKind == HE) ? lastShotKind : NONE;", "return (lastShotKind == AP || lastShotKind == HE) ? lastShotKind : NONE;"),
    ("sevenseg-wrong-table", "crew/client/CrewSevenSeg.java", "0x3F, 0x06, 0x5B", "0x3F, 0x06, 0x5F"),
    ("reticle-off-centre", "crew/client/CrewM1Reticle.java", "double cx = w / 2.0, cy = h / 2.0;", "double cx = w / 2.0 + 3, cy = h / 2.0;"),
    ("keys-ctrl-ignored", "crew/client/ScopeM1Keys.java", "out |= 1 << (ctrl ? DUMP : LASE);", "out |= 1 << LASE;"),
]


def build(tree):
    out = tempfile.mkdtemp(prefix="scope_m1_cls_")
    srcs = [os.path.join(tree, p) for p in REAL]
    h = os.path.join(out, "ScopeM1Checks.java")
    with open(h, "w", encoding="utf-8") as f:
        f.write(HARNESS)
    r = subprocess.run(["javac", "-nowarn", "-d", out] + srcs + [h], capture_output=True, text=True)
    if r.returncode != 0:
        return out, r.stdout + r.stderr
    return out, None


def run(tree):
    out, err = build(tree)
    try:
        if err:
            return False, "COMPILE\n" + err
        r = subprocess.run(["java", "-cp", out, "ScopeM1Checks"], capture_output=True, text=True)
        txt = "\n".join(l for l in (r.stdout + r.stderr).splitlines() if not l.startswith("Picked up"))
        return r.returncode == 0, txt
    finally:
        shutil.rmtree(out, ignore_errors=True)


def mutate(only=None):
    killed = alive = 0
    for name, rel, old, new in MUTATIONS:
        if only and only not in name:
            continue
        tmp = tempfile.mkdtemp(prefix="scope_m1_mut_")
        try:
            for p in REAL:
                dst = os.path.join(tmp, p)
                os.makedirs(os.path.dirname(dst), exist_ok=True)
                shutil.copy(os.path.join(SRC, p), dst)
            target = os.path.join(tmp, BASE, rel)
            with open(target, encoding="utf-8") as f:
                txt = f.read()
            if old not in txt:
                print("MUTATION %s: pattern not found (stale)" % name)
                alive += 1
                continue
            with open(target, "w", encoding="utf-8") as f:
                f.write(txt.replace(old, new, 1))
            okk, out = run(tmp)
            if okk:
                alive += 1
                print("MUTATION %s: SURVIVED" % name)
            else:
                killed += 1
                fails = [l for l in out.splitlines() if l.startswith("FAIL") or l.startswith("COMPILE")]
                print("MUTATION %s: killed (%s)" % (name, "; ".join(fails[:3])))
        finally:
            shutil.rmtree(tmp, ignore_errors=True)
    print("MUTATIONS killed=%d survived=%d" % (killed, alive))
    return alive == 0


if __name__ == "__main__":
    args = sys.argv[1:]
    only = next((a.split("=", 1)[1] for a in args if a.startswith("--only=")), None)
    if "--mutate" in args or only:
        sys.exit(0 if mutate(only) else 1)
    okk, out = run(SRC)
    print(out)
    sys.exit(0 if okk else 1)
