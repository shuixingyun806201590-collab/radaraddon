#!/usr/bin/env python3
"""LANCE-2 light lance animation / emissive / heat / smoke - offline tests.

Real pure classes (LanceAnimMath / LanceAnimPose / LanceSmokeMath / LancePhase / LanceStage / LanceTuning) through javac:
  1 keyframes per phase (charge / fire / overload / cool / idle) against the art bbmodel
  2 emissive only while charging and in the first 0.6 s of fire; lens glow by phase
  3 heat overlay: continuous, warm then hot, red-hot full-bright follows hot
  4 smoke rhythm and budget (thermal_fx.json: 0.25 s spacing, bursts after stop, 2.3 s life, widths, rise)
  5 facing rotation == blockstate JSON
Resource / source contracts: static OBJ + parts == art OBJ (verbatim geometry), pivots == bbmodel origins, fin-only heat
atlases, emissive only on the charge bars, BER drawn through Create for Flywheel on/off (no Flywheel / Tesselator refs),
channel still light_lance v1, server no longer swaps heat block states. Mutations of the production source must fail.
Run: python tools/ai/test_light_lance_anim.py
"""
import io
import json
import re
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_munition_terrain import java_tools  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources/assets/radaraddon"
L = "cannon/lance/"
PURE = [L + n + ".java" for n in ("LanceAnimMath", "LanceAnimPose", "LanceSmokeMath", "LancePhase", "LanceStage", "LanceTuning",
                                   "LanceSoundPlan", "LanceSoundCue", "LanceSoundEmitter", "LanceBeamColor")]
ART_REF = "origin/art/cbc-light-lance-20261106"
ART = "docs/ai/assets/cbc_light_lance_20261106"
LANCE1 = "c30aedd6"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r"""
package com.yourname.radaraddon.cannon.lance;
public class AnimHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static boolean near(double a, double b) { return Math.abs(a - b) < 1e-6; }
    static LanceAnimPose P(LancePhase ph, double c, double f, double s, double h) { return LanceAnimMath.pose(ph, c, f, s, h); }
    public static void main(String[] a) {
        // 1 keyframes
        LanceAnimPose idle = P(LancePhase.IDLE, 0, 0, 0, 0);
        ok(idle.leverDeg == 0 && idle.lensForward == 0 && !idle.chargeVisible() && idle.fanDeg == 0 && idle.emissive == 0 && idle.lensGlow == 0, "idle = rest");
        LanceAnimPose c0 = P(LancePhase.CHARGING, 0, 0, 0, 0), ch = P(LancePhase.CHARGING, 0.5, 0, 0, 0), c1 = P(LancePhase.CHARGING, 1, 0, 0, 0);
        ok(near(c0.leverDeg, 0) && near(ch.leverDeg, -17.5) && near(c1.leverDeg, -35), "charge: lever 0 -> -35 deg (art focus_lever X)");
        ok(near(c0.lensForward, 0) && near(ch.lensForward, 0.04) && near(c1.lensForward, 0.08), "charge: lens forward 0 -> 0.08 block");
        ok(!c0.chargeVisible() && ch.chargeVisible() && near(c1.chargeScale, 1.0), "charge: bars scale 0.001 -> 1");
        double prev = -1; boolean mono = true;
        for (int i = 0; i <= 70; i++) { double v = P(LancePhase.CHARGING, i / 70.0, 0, 0, 0).chargeScale; mono &= v >= prev; prev = v; }
        ok(mono, "charge bars grow monotonically over the 3.5 s charge");
        ok(near(LanceAnimMath.fireChargeScale(0), 1) && near(LanceAnimMath.fireChargeScale(0.075), 1.1) && near(LanceAnimMath.fireChargeScale(0.15), 1.2) && near(LanceAnimMath.fireChargeScale(0.45), 1.0)
                && near(LanceAnimMath.fireChargeScale(0.6), 0.001) && near(LanceAnimMath.fireChargeScale(3), 0.001), "fire: 1 -> 1.2 (0.15) -> 1 (0.45) -> 0.001 (0.6)");
        LanceAnimPose f = P(LancePhase.FIRING, 0, 2.0, 0, 0.5);
        ok(near(f.leverDeg, -35) && near(f.lensForward, 0.08) && !f.chargeVisible(), "fire hold: lever/lens held, bars gone after 0.6 s");
        LanceAnimPose cool0 = P(LancePhase.COOLING, 0, 0, 0, 0.8), coolH = P(LancePhase.COOLING, 0, 0, 1.3, 0.8), coolE = P(LancePhase.COOLING, 0, 0, 2.6, 0.5), coolL = P(LancePhase.COOLING, 0, 0, 9, 0.2);
        ok(near(cool0.leverDeg, -35) && near(coolH.leverDeg, -17.5) && near(coolE.leverDeg, 0) && near(coolL.leverDeg, 0), "cool: lever back to 0 over 2.6 s");
        ok(near(cool0.lensForward, 0.08) && near(coolH.lensForward, 0.04) && near(coolE.lensForward, 0), "cool: lens back over 2.6 s");
        ok(near(coolH.fanDeg, (1.3 * 1080 / 2.6) % 360) && near(LanceAnimMath.FAN_DEG_PER_SECOND, 1080 / 2.6), "cool: fan 1080 deg per 2.6 s");
        ok(P(LancePhase.COOLING, 0, 0, 5.0, 0.3).fanDeg != P(LancePhase.COOLING, 0, 0, 5.05, 0.3).fanDeg, "fan keeps turning through a long cooldown");
        ok(f.fanDeg == 0 && c1.fanDeg == 0, "fan only turns while cooling");
        // 2 emissive
        ok(c1.emissive == 1 && ch.emissive > 0 && c0.emissive == 0, "emissive follows charge");
        ok(P(LancePhase.FIRING, 0, 0.3, 0, 0).emissive == 1 && P(LancePhase.FIRING, 0, 0.7, 0, 0).emissive == 0, "emissive in the first 0.6 s of fire only");
        ok(P(LancePhase.OVERLOAD, 0, 0.1, 0, 1).emissive == 1, "overload entry flash");
        ok(cool0.emissive == 0 && coolL.emissive == 0 && idle.emissive == 0, "no emissive while cooling/idle");
        ok(P(LancePhase.OVERLOAD, 0, 1.0, 0, 1).lensGlow != P(LancePhase.OVERLOAD, 0, 1.08, 0, 1).lensGlow && f.lensGlow > 0.5, "lens glows while firing, pulses in overload");
        // 3 heat
        double pw = 0, ph = 0; boolean cont = true, monoH = true;
        for (int i = 0; i <= 1000; i++) {
            LanceAnimPose p = P(LancePhase.FIRING, 0, 2, 0, i / 1000.0);
            if (i > 0) { cont &= Math.abs(p.warmAlpha - pw) <= 0.0021 && Math.abs(p.hotAlpha - ph) <= 0.0021; monoH &= p.warmAlpha >= pw && p.hotAlpha >= ph; }
            pw = p.warmAlpha; ph = p.hotAlpha;
            if (p.hotLight != p.hotAlpha) { cont = false; }
        }
        ok(cont, "heat overlay continuous (no steps), hot light follows hot");
        ok(monoH, "heat overlay monotonic");
        LanceAnimPose h0 = P(LancePhase.FIRING, 0, 2, 0, 0), h4 = P(LancePhase.FIRING, 0, 2, 0, 0.4), h1 = P(LancePhase.FIRING, 0, 2, 0, 1);
        ok(h0.warmAlpha == 0 && h0.hotAlpha == 0 && near(h4.warmAlpha, 0.8) && h4.hotAlpha == 0 && h1.warmAlpha == 1 && h1.hotAlpha == 1, "warm first, then red-hot");
        ok(P(LancePhase.COOLING, 0, 0, 1, 0.3).warmAlpha > 0, "heat shown while cooling");
        // 4 smoke
        int n = 0; for (long t = 0; t < 20; t++) if (LanceSmokeMath.emits(LancePhase.FIRING, 0.5, t, 0)) n++;
        ok(n == 4, "firing: one puff per module every 0.25 s, got " + n + "/s");
        ok(LanceSmokeMath.emits(LancePhase.FIRING, 0.5, 0, 0) != LanceSmokeMath.emits(LancePhase.FIRING, 0.5, 0, 1), "modules staggered");
        int live = 0; for (long t = 0; t < LanceSmokeMath.LIFE_TICKS; t++) for (int m = 0; m < 4; m++) if (LanceSmokeMath.emits(LancePhase.FIRING, 1, t, m)) live++;
        ok(live <= LanceSmokeMath.PER_LANCE && live >= 30, "four radiators stay inside the 40-sprite budget: " + live);
        int cn = 0; for (long t = 0; t < 20; t++) if (LanceSmokeMath.emits(LancePhase.COOLING, 0.5, t, 0)) cn++;
        ok(cn == 2 && !LanceSmokeMath.emits(LancePhase.COOLING, 0.1, 0, 0), "cooling: every 0.5 s while heat > 0.15");
        ok(!LanceSmokeMath.emits(LancePhase.IDLE, 1, 0, 0) && !LanceSmokeMath.emits(LancePhase.CHARGING, 1, 0, 0), "no smoke idle/charging");
        ok(LanceSmokeMath.burst(LancePhase.COOLING, 2) && LanceSmokeMath.burst(LancePhase.COOLING, 4) && !LanceSmokeMath.burst(LancePhase.COOLING, 3)
                && !LanceSmokeMath.burst(LancePhase.COOLING, 0) && !LanceSmokeMath.burst(LancePhase.FIRING, 2), "two bursts after stop (+0.1 s, +0.2 s)");
        ok(LanceSmokeMath.leftVent(0) != LanceSmokeMath.leftVent(1), "vents alternate");
        ok(LanceSmokeMath.LIFE_TICKS == 46, "life 2.3 s");
        double wmin = LanceSmokeMath.BASE_WIDTH_MIN * LanceSmokeMath.NORMAL_SCALE, wmax = LanceSmokeMath.BASE_WIDTH_MAX * LanceSmokeMath.NORMAL_SCALE;
        ok(wmin >= 1.2 && wmax <= 2.85, "normal width ~1.2-2.8: " + wmin + "-" + wmax);
        double bmin = LanceSmokeMath.BASE_WIDTH_MIN * LanceSmokeMath.BURST_SCALE, bmax = LanceSmokeMath.BASE_WIDTH_MAX * LanceSmokeMath.BURST_SCALE;
        ok(Math.abs(bmin - 1.65) < 0.05 && Math.abs(bmax - 3.25) < 0.1, "burst width ~1.65-3.25: " + bmin + "-" + bmax);
        ok(near(LanceSmokeMath.rise(0) * 20, 0.85) && near(LanceSmokeMath.rise(1) * 20, 1.54), "rise 0.85-1.54 block/s");
        // 6 sound plan: triggers and emitters
        java.util.List<LanceSoundCue> q;
        q = LanceSoundPlan.onTransition(LancePhase.IDLE, LancePhase.CHARGING, 0);
        ok(q.equals(java.util.List.of(LanceSoundCue.CHARGE)) && LanceSoundCue.CHARGE.emitter == LanceSoundEmitter.MUZZLE, "charge sound at the muzzle on charge start");
        q = LanceSoundPlan.onTransition(LancePhase.CHARGING, LancePhase.FIRING, 0);
        ok(q.equals(java.util.List.of(LanceSoundCue.FIRE_START, LanceSoundCue.FIRE_LOOP)), "fire start + loop on beam start " + q);
        ok(!LanceSoundCue.FIRE_START.loop && LanceSoundCue.FIRE_LOOP.loop && LanceSoundCue.FIRE_LOOP.delayTicks == 86, "loop joins after the 4.29 s start");
        ok(LanceSoundPlan.onTransition(LancePhase.FIRING, LancePhase.COOLING, 0.3).equals(java.util.List.of(LanceSoundCue.STOP)), "cool stop: stop only");
        ok(LanceSoundPlan.onTransition(LancePhase.FIRING, LancePhase.COOLING, 0.7).equals(java.util.List.of(LanceSoundCue.STOP, LanceSoundCue.VENT)), "hot stop: stop + vent");
        ok(LanceSoundCue.VENT.emitter == LanceSoundEmitter.RADIATOR && LanceSoundCue.VENT.delayTicks == LanceSmokeMath.BURST_TICKS[0], "vent from the radiator with the first smoke burst");
        ok(LanceSoundPlan.onTransition(LancePhase.OVERLOAD, LancePhase.DESTROYED, 1).isEmpty(), "no stop sound on self-destruct");
        ok(LanceSoundPlan.onTransition(LancePhase.COOLING, LancePhase.IDLE, 0).equals(java.util.List.of(LanceSoundCue.READY)), "ready when cooled");
        ok(LanceSoundPlan.onTransition(LancePhase.CHARGING, LancePhase.IDLE, 0).isEmpty(), "aborted charge: silent");
        ok(LanceSoundPlan.onTransition(LancePhase.FIRING, LancePhase.OVERLOAD, 1).isEmpty(), "overload entry keeps the loop going");
        ok(LanceSoundCue.IMPACT_LOOP.emitter == LanceSoundEmitter.HIT && LanceSoundCue.IMPACT_LOOP.loop, "impact loops at the hit point");
        ok(LanceSoundPlan.impactLoop(LancePhase.FIRING, true) && !LanceSoundPlan.impactLoop(LancePhase.FIRING, false) && !LanceSoundPlan.impactLoop(LancePhase.COOLING, true), "impact only while hitting");
        ok(LanceSoundPlan.overloadBeep(LancePhase.OVERLOAD, 0) && LanceSoundPlan.overloadBeep(LancePhase.OVERLOAD, 40) && !LanceSoundPlan.overloadBeep(LancePhase.OVERLOAD, 10)
                && !LanceSoundPlan.overloadBeep(LancePhase.FIRING, 0), "overload alarm once per second");
        // 7 beam colour gradient (user 11-06): continuous colour, damage stage still steps
        int[] c0r = LanceBeamColor.colors(0, 1, 1), c40 = LanceBeamColor.colors(40, 1, 1), c80 = LanceBeamColor.colors(80, 2, 1),
              c160 = LanceBeamColor.colors(160, 3, 1), c240 = LanceBeamColor.colors(240, 4, 1), c300 = LanceBeamColor.colors(300, 4, 1);
        ok(c0r[0] == LanceStage.RED.shell && c40[0] == LanceStage.RED.shell, "red held in the first part of the red stage");
        ok(c80[0] == LanceStage.YELLOW.shell && c160[0] == LanceStage.WHITE.shell && c240[0] == LanceStage.BLUE.shell, "stage start = that stage's colour");
        ok(c300[0] == LanceStage.BLUE.shell && c300[1] == LanceStage.BLUE.core, "pale blue stays (overload)");
        int[] mid = LanceBeamColor.colors(72, 1, 1);
        ok(mid[0] != LanceStage.RED.shell && mid[0] != LanceStage.YELLOW.shell, "colour is between red and yellow late in the red stage");
        int maxJump = 0;
        int[] prevC = LanceBeamColor.colors(0, 1, 1);
        for (int i = 1; i <= 4 * 300; i++) {
            double ft = i / 4.0;
            int st = LanceTuning.stageAt((int) Math.floor(ft), 1);
            int[] c = LanceBeamColor.colors(ft, st, 1);
            for (int k = 0; k < 2; k++) for (int sh = 0; sh <= 16; sh += 8)
                maxJump = Math.max(maxJump, Math.abs(((c[k] >> sh) & 255) - ((prevC[k] >> sh) & 255)));
            prevC = c;
        }
        ok(maxJump <= 6, "no colour jumps over a quarter tick, incl. stage boundaries: " + maxJump);
        ok(LanceBeamColor.colors(200, 2, 1)[0] == LanceStage.WHITE.shell && LanceBeamColor.colors(10, 3, 1)[0] == LanceStage.WHITE.shell,
                "client estimate clamped to the server stage window");
        int r4 = 4; double end4 = LanceTuning.stageStart(2, r4);
        ok(LanceBeamColor.colors(end4 * 0.55, 1, r4)[0] == LanceStage.RED.shell && LanceBeamColor.colors(end4 * 0.9, 1, r4)[0] != LanceStage.RED.shell,
                "blend window stretches with radiators");
        ok(LanceBeamColor.mix(0x000000, 0xFFFFFF, 0.5) == 0x808080, "mix");
        // 5 facing
        String[] fs = {"north", "east", "south", "west", "up", "down"};
        StringBuilder sb = new StringBuilder();
        for (String s : fs) { int[] r = LanceAnimMath.facingRotation(s); sb.append(s).append('=').append(r[0]).append(',').append(r[1]).append(';'); }
        System.out.println("FACING " + sb);
        System.out.println(fails == 0 ? "HARNESS OK" : ("HARNESS FAILS " + fails));
        System.exit(fails == 0 ? 0 : 1);
    }
}
"""


def run(sources):
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="lance-anim-") as d:
        w = Path(d)
        files = []
        for rel, text in sources.items():
            p = w / "src/com/yourname/radaraddon" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        h = w / "src/com/yourname/radaraddon/cannon/lance/AnimHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files.append(str(h))
        c = subprocess.run([javac, "-nowarn", "-d", str(w / "out")] + files, capture_output=True, text=True)
        if c.returncode:
            return False, "javac " + c.stderr[-1500:]
        r = subprocess.run([java, "-cp", str(w / "out"), "com.yourname.radaraddon.cannon.lance.AnimHarness"], capture_output=True, text=True, timeout=60)
        return r.returncode == 0, r.stdout


def near(a, b, tol=0.033):
    """Same objects, faces and UVs; each vertex coordinate within tol (lance_obj_zfix moves flush faces <= 8 x 0.004)."""
    if set(a) != set(b):
        return False
    for name in a:
        fa, fb = a[name], b[name]
        if len(fa) != len(fb):
            return False
        for x, y in zip(fa, fb):
            if len(x) != len(y):
                return False
            for (va, ta), (vb, tb) in zip(x, y):
                if ta != tb or any(abs(float(i) - float(j)) > tol for i, j in zip(va, vb)):
                    return False
    return True


def objs(text):
    out, cur, v, vt = {}, None, [], []
    for line in text.splitlines():
        p = line.split()
        if not p:
            continue
        if p[0] == "o":
            cur = p[1]
            out[cur] = []
        elif p[0] == "v":
            v.append(tuple(p[1:4]))
        elif p[0] == "vt":
            vt.append(tuple(p[1:3]))
        elif p[0] == "f":
            out[cur].append(tuple((v[int(c.split("/")[0]) - 1], vt[int(c.split("/")[1]) - 1]) for c in p[1:]))
    return out


def git_show(ref, path):
    r = subprocess.run(["git", "-C", str(ROOT), "show", f"{ref}:{path}"], capture_output=True)
    return r.stdout if r.returncode == 0 else None


def main():
    src = {k: (J / k).read_text(encoding="utf-8") for k in PURE}
    ok, out = run(src)
    check(ok, "harness\n" + out)
    m = re.search(r"FACING (\S+)", out or "")
    facing = dict(x.split("=") for x in m.group(1).strip(";").split(";")) if m else {}
    for blk in ("receiver", "radiator", "guide", "muzzle"):
        bs = json.loads((RES / f"blockstates/light_lance_{blk}.json").read_text(encoding="utf-8"))["variants"]
        for key, var in bs.items():
            f = re.search(r"facing=(\w+)", key).group(1)
            check(facing.get(f) == f"{var.get('x', 0)},{var.get('y', 0)}", f"BER facing rotation == blockstate {blk} {key}")

    MUT = [
        (L + "LanceAnimMath.java", "public static final double LEVER_FULL_DEG = -35.0;", "public static final double LEVER_FULL_DEG = 35.0;", "lever sign"),
        (L + "LanceAnimMath.java", "if (t < 0.15) return lerp(1.0, 1.2, t / 0.15);", "if (t < 0.15) return 1.0;", "no fire flash"),
        (L + "LanceAnimMath.java", "public static final double FIRE_SECONDS = 0.6;", "public static final double FIRE_SECONDS = 6.0;", "bars never hide"),
        (L + "LanceAnimMath.java", "                p.lensGlow = 0.3 * k;", "                p.lensGlow = 0.3 * k;\n                p.emissive = k;", "emissive while cooling"),
        (L + "LanceAnimMath.java", "p.hotAlpha = clamp01(2 * h - 1);", "p.hotAlpha = h > 0.5 ? 1 : 0;", "stepped heat"),
        (L + "LanceAnimMath.java", "p.fanDeg = (t * FAN_DEG_PER_SECOND) % 360.0;", "p.fanDeg = 0;", "fan still"),
        (L + "LanceAnimMath.java", 'case "up": return new int[]{270, 0};', 'case "up": return new int[]{90, 0};', "facing up wrong"),
        (L + "LanceSmokeMath.java", "public static final int SPACING_FIRING = 5;", "public static final int SPACING_FIRING = 2;", "smoke too dense"),
        (L + "LanceSmokeMath.java", "public static final int[] BURST_TICKS = {2, 4};", "public static final int[] BURST_TICKS = {2};", "one burst"),
        (L + "LanceSmokeMath.java", "return heat > COOLING_MIN_HEAT && ", "return ", "cooling smoke when cold"),
        (L + "LanceSmokeMath.java", "public static final double BURST_SCALE = 0.233;", "public static final double BURST_SCALE = 0.5;", "burst too big"),
        (L + "LanceSoundPlan.java", "public static final double VENT_MIN_HEAT = 0.5;", "public static final double VENT_MIN_HEAT = 0.0;", "vent on every stop"),
        (L + "LanceSoundPlan.java", "if (before == LancePhase.COOLING && after == LancePhase.IDLE)", "if (after == LancePhase.IDLE)", "ready after abort"),
        (L + "LanceSoundPlan.java", " && after != LancePhase.DESTROYED", "", "stop sound on self-destruct"),
        (L + "LanceSoundCue.java", "FIRE_LOOP(LanceSoundEmitter.MUZZLE, true, 86)", "FIRE_LOOP(LanceSoundEmitter.MUZZLE, true, 0)", "loop overlaps start"),
        (L + "LanceSoundCue.java", "IMPACT_LOOP(LanceSoundEmitter.HIT, true, 0)", "IMPACT_LOOP(LanceSoundEmitter.MUZZLE, true, 0)", "impact at the gun"),
        (L + "LanceBeamColor.java", "public static final double BLEND_FRACTION = 0.4;", "public static final double BLEND_FRACTION = 0.0;", "colour jumps"),
        (L + "LanceBeamColor.java", "double t = Math.max(start, Math.min(end, Double.isFinite(fireTicks) ? fireTicks : start));", "double t = fireTicks;", "estimate not clamped"),
        (L + "LanceBeamColor.java", "f = f * f * (3 - 2 * f);", "f = f > 0.5 ? 1 : 0;", "stepped blend"),
    ]
    for rel, old, new, why in MUT:
        if src[rel].count(old) != 1:
            check(False, f"mutation anchor ({why})")
            continue
        mm = dict(src)
        mm[rel] = src[rel].replace(old, new)
        good, mout = run(mm)
        if good and why == "facing up wrong":
            fm = re.search(r"FACING (\S+)", mout)
            good = fm and "up=270,0" in fm.group(1)
        check(not good, f"mutation survived: {why}")

    # ---- art: static + parts == full art OBJ, verbatim geometry
    art_ok = git_show(ART_REF, f"{ART}/receiver_module.obj") is not None
    if not art_ok:
        print("SKIP art comparisons (art branch not fetched)")
    parts = {"receiver": ["receiver_lever", "receiver_fan"], "muzzle": ["muzzle_focus_seats", "muzzle_focus_lens", "muzzle_charge"],
             "radiator": [], "guide": []}
    moving_names = set()
    for mod, plist in parts.items():
        static = objs((RES / f"models/block/light_lance/{mod}_module.obj").read_text(encoding="utf-8"))
        merged = dict(static)
        for p in plist:
            po = objs((RES / f"models/block/light_lance/parts/{p}.obj").read_text(encoding="utf-8"))
            check(not (set(po) & set(static)), f"{p} objects removed from the static {mod} model")
            moving_names |= set(po)
            merged.update(po)
        if art_ok:
            full = objs(git_show(ART_REF, f"{ART}/{mod}_module.obj").decode("utf-8"))
            check(near(merged, full), f"{mod}: static + parts == art OBJ (same UVs, faces; vertices within the 11-06 anti-flicker nudge)")
            fullf = objs((RES / f"models/block/light_lance/{mod}_full.obj").read_text(encoding="utf-8"))
            check(near(fullf, full), f"{mod}_full.obj (item) == art OBJ (within the anti-flicker nudge)")
    check(moving_names == {"lever_hub", "lever_arm", "lever_grip", "fan_hub", "fan_blade_0", "fan_blade_1", "fan_blade_2", "fan_blade_3",
                           "lens_inner_seat_0", "lens_inner_seat_1", "lens_inner_seat_2", "lens_inner_seat_3", "pixel_focus_lens",
                           "charge_edge_-1", "charge_edge_1"}, f"moving objects = art bones focus_lever/cooling_fan/focus/charge: {sorted(moving_names)}")
    for it in ("receiver", "radiator", "guide", "muzzle"):
        im = json.loads((RES / f"models/item/light_lance_{it}.json").read_text(encoding="utf-8"))
        check(im["parent"].endswith(f"{it}_item"), f"item {it} shows the full model")

    # ---- pivots == bbmodel origins
    am = (J / L / "LanceAnimMath.java").read_text(encoding="utf-8")
    if art_ok:
        bb = json.loads(git_show(ART_REF, f"{ART}/light_lance.bbmodel"))
        org = {}

        def walk(o):
            for c in o:
                if isinstance(c, dict):
                    org[c["name"]] = c.get("origin")
                    walk(c.get("children", []))
        walk(bb["outliner"])

        def arr(name):
            mm = re.search(name + r" = \{([^}]*)\}", am)
            return [float(x) for x in mm.group(1).split(",")]
        lv, fn, cp = arr("LEVER_PIVOT"), arr("FAN_PIVOT"), arr("CHARGE_PIVOT")
        exp_l = [x / 16 for x in org["focus_lever"]]
        exp_f = [x / 16 for x in org["cooling_fan"]]
        exp_c = [org["charge"][0] / 16, org["charge"][1] / 16, org["charge"][2] / 16 + 3]  # muzzle block is 3 ahead (z -3)
        check(all(abs(a - b) < 1e-3 for a, b in zip(lv, exp_l)), f"lever pivot {lv} == {exp_l}")
        check(all(abs(a - b) < 1e-3 for a, b in zip(fn, exp_f)), f"fan pivot {fn} == {exp_f}")
        check(all(abs(a - b) < 1e-3 for a, b in zip(cp, exp_c)), f"charge pivot {cp} == {exp_c}")
        anims = {a["name"]: a for a in bb["animations"]}
        check(abs(anims["cool"]["length"] - 2.6) < 1e-6 and abs(anims["fire"]["length"] - 0.6) < 1e-6, "art fire 0.6 s / cool 2.6 s")
        kf = [k for an in anims["charge"]["animators"].values() for k in an["keyframes"] if k["channel"] == "rotation" and k["time"] == 1.8]
        check(any(abs(float(k["data_points"][0]["x"]) + 35) < 1e-6 for k in kf), "art lever -35 deg at end of charge")

    # ---- fin-only heat atlases, emissive on charge bars only
    try:
        from PIL import Image
        if art_ok:
            mask = Image.open(io.BytesIO(git_show(ART_REF, f"{ART}/light_lance_heat_mask.png"))).convert("RGBA")
            for t in ("light_lance_heat_warm", "light_lance_heat_hot"):
                fin = Image.open(RES / f"textures/block/light_lance/{t}_fins.png").convert("RGBA")
                src_img = Image.open(io.BytesIO(git_show(ART_REF, f"{ART}/{t}.png"))).convert("RGBA")
                bad = 0
                for y in range(0, 512):
                    for x in range(0, 512):
                        mr = mask.getpixel((x, y))
                        inside = mr[3] > 0 and sum(mr[:3]) > 0
                        fp = fin.getpixel((x, y))
                        if inside and fp != src_img.getpixel((x, y)):
                            bad += 1
                        if not inside and fp[3] != 0:
                            bad += 1
                check(bad == 0, f"{t}_fins = art heat atlas inside the art mask, transparent outside ({bad} bad px)")
    except ImportError:
        print("SKIP PIL checks")
    em = json.loads((RES / "models/block/light_lance/parts/muzzle_charge_emissive.json").read_text(encoding="utf-8"))
    check(em["textures"]["lance"].endswith("light_lance_emissive") and em["model"].endswith("parts/muzzle_charge.obj"), "emissive model = charge bars + art emissive atlas")
    check((RES / "textures/block/light_lance/light_lance_emissive.png").is_file(), "emissive atlas installed")
    zf = subprocess.run([sys.executable, str(ROOT / "tools/ai/lance_obj_zfix.py"), "--check"], capture_output=True, text=True)
    check(zf.returncode == 0, "11-06 flicker: no flush coplanar same-facing faces left in the lance OBJs: " + zf.stdout[-300:])
    inst = subprocess.run([sys.executable, str(ROOT / "tools/ai/install_light_lance_assets.py"), "--check"], capture_output=True, text=True)
    if art_ok:
        check(inst.returncode == 0, "installed assets reproducible from the art branch: " + inst.stdout + inst.stderr[-200:])

    # ---- sounds: every cue has an event + mono ogg from the art hand-off; client maps every cue
    sj = json.loads((RES / "sounds.json").read_text(encoding="utf-8"))
    cue_src = (J / L / "LanceSoundCue.java").read_text(encoding="utf-8")
    cues = re.findall(r"^\s+([A-Z_]+)\(LanceSoundEmitter", cue_src, re.M)
    cli_src = (J / L / "client/LanceClientBeams.java").read_text(encoding="utf-8")
    ev_name = {"CHARGE": "charge", "FIRE_START": "fire_start", "FIRE_LOOP": "fire_loop", "IMPACT_LOOP": "impact", "STOP": "stop",
               "VENT": "vent", "READY": "ready", "OVERLOAD": "overload"}
    check(set(cues) == set(ev_name), f"cue set {cues}")
    import shutil as _sh
    fp = _sh.which("ffprobe")
    for c in cues:
        n = ev_name[c]
        check(re.search(rf"case {c} -> LanceRegistry\.SND_", cli_src) is not None, f"client plays {c}")
        e = sj.get("light_lance_" + n)
        check(e is not None and e["sounds"][0]["name"] == f"radaraddon:light_lance/{n}", f"sounds.json light_lance_{n}")
        ogg = RES / f"sounds/light_lance/{n}.ogg"
        check(ogg.is_file(), f"{n}.ogg")
        if fp and ogg.is_file():
            ch = subprocess.run([fp, "-v", "error", "-show_entries", "stream=channels", "-of", "csv=p=0", str(ogg)], capture_output=True, text=True).stdout.strip()
            check(ch == "1", f"{n}.ogg mono")
    if fp:
        d = float(subprocess.run([fp, "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(RES / "sounds/light_lance/fire_start.ogg")],
                                 capture_output=True, text=True).stdout.strip())
        check(abs(d * 20 - 86) < 1, "FIRE_LOOP delay 86 == fire_start length")
    snd = (ROOT / "tools/ai/install_light_lance_sounds.py").read_text(encoding="utf-8")
    check('"laser_reload_01"' in snd and '"laser_post_fire_01"' in snd and "asetrate" in snd, "ready/overload/vent cut from the raw art audio (no synthesis)")
    gen = (ROOT / "tools/ai/gen_light_lance_placeholder_sounds.py").read_text(encoding="utf-8")
    check("if not names:" in gen, "synthesis generator is fallback-only")
    bcr = (J / "client/beam/BeamColumnRenderer.java").read_text(encoding="utf-8")
    check("PIXEL_HALO_STEPS" in bcr and re.search(r"for \(int k = 0; k < PIXEL_HALO_STEPS\.length", bcr), "beam pixel halo steps")
    stg = (J / L / "LanceStage.java").read_text(encoding="utf-8")
    cores = [int(x, 16) for x in re.findall(r"\(\d, 0x[0-9A-F]{6}, 0x([0-9A-F]{6})\)", stg)]
    check(len(cores) == 5 and all(min((c >> 16) & 255, (c >> 8) & 255, c & 255) >= 0xD8 for c in cores[1:]), "white core for every stage")

    # ---- source contracts
    def code(rel):
        return re.sub(r"/\*.*?\*/|//[^\n]*", "", (J / rel).read_text(encoding="utf-8"), flags=re.S)
    ber = code(L + "client/LanceModuleRenderer.java")
    check("implements BlockEntityRenderer" in ber and "Sheets.cutoutBlockSheet()" in ber and "Sheets.translucentCullBlockSheet()" in ber,
          "BER uses the buffers it is given (Create passes the contraption transform: Flywheel on and off)")
    check("flywheel" not in ber.lower() and "Tesselator" not in ber and "RenderLevelStageEvent" not in ber and "PitchOrientedContraptionEntity" not in ber
          and "VsPhysics" not in ber, "BER has no own world transform / Flywheel / Tesselator dependency")
    check("LightTexture.FULL_BRIGHT" in ber and "CHARGE_EMISSIVE" in ber, "emissive full-bright")
    check(re.search(r"case RECEIVER ->.*LEVER.*FAN.*heat\(", ber, re.S) and re.search(r"case MUZZLE ->.*SEATS.*LENS.*CHARGE", ber, re.S)
          and "case RADIATOR -> heat(" in ber, "parts drawn on the right modules")
    check("shouldRenderOffScreen" in ber and "getViewDistance" in ber, "receiver overhang not culled early; view distance bounded")
    setup = code(L + "client/LanceClientSetup.java")
    check("registerBlockEntityRenderer(LanceRegistry.BE.get(), LanceModuleRenderer::new)" in setup and "RegisterAdditional" in setup
          and "LanceModuleRenderer.ALL" in setup, "BER + additional models registered")
    for rl in re.findall(r'rl\("([^"]+)"\)', (J / L / "client/LanceModuleRenderer.java").read_text(encoding="utf-8")):
        check((RES / f"models/block/light_lance/{rl}.json").is_file(), f"model json for {rl}")
    beams = code(L + "client/LanceClientBeams.java")
    check("presentBlockEntities" in beams and "clientLanceId = id" in beams and "static LanceAnimPose poseFor(" in beams, "contraption BEs bound to the lance state")
    check("LanceBeamColor.colors(" in beams and "beamColors(l, partial)" in beams and "l.stage.core, l.stage.shell" not in beams,
          "client beam/lens colour from the gradient")
    check("LanceSmokeMath.emits(" in beams and "LanceSmokeMath.burst(" in beams and "setParticleSpeed" in beams and "WHITETRAILSMOKE_1" in beams,
          "smoke rhythm from LanceSmokeMath, bread frames, controlled rise")
    srv = code(L + "LanceServer.java")
    check("applyHeat(poce, c, r, step.heat)" not in srv and "applyHeat(poce, c, r, 0.0)" in srv, "server no longer swaps heat block states")
    # LANCE-2 itself added no packet fields; the later ship-beam fix bumped the channel to v2 (test_light_lance_ship.py)
    pk = (J / L / "LanceBeamPacket.java").read_text(encoding="utf-8")
    v1_tail = "b.writeDouble(m.tx);\n        b.writeDouble(m.ty);\n        b.writeDouble(m.tz);"
    check(v1_tail in pk and "b.writeByte(m.charge);" in pk, "v1 field order kept in the beam packet")
    for f in sorted((J / L).rglob("*.java")):
        t = f.read_text(encoding="utf-8")
        nested = [n for n in re.findall(r"\n\s+(?:public |private |protected )?(?:static )?(?:final )?(?:class|enum|record)\s+(\w+)", t) if n != "Pose"]
        check(not nested, f"top-level types only: {f.name} {nested}")

    print(f"PASS {PASS} FAIL {FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
