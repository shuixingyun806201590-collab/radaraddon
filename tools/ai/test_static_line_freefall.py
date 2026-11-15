#!/usr/bin/env python3
"""PC-6 r3 (user 11-15 "我希望自动开伞能等人出飞机后 下降50多格再开伞或者玩家也能自己手动开伞"): hooked to the static line
cable, a jumper out of the door is armed, not opened - the pack opens itself after StaticLineMath.FREEFALL (50) blocks of
free fall, or sooner if the ground comes within StaticLineMath.safeHeight of his fall speed; until then he may pull it
himself (the worn pack's empty-hand / block / key pulls, unchanged).
  F1 safeHeight covers the real opening: for every fall speed up to Minecraft's terminal speed, ParachuteMath's round
     canopy (stepRound) slows to under HARD_LANDING inside it, with 2 blocks to spare;
  F2 opensFree: 50 fallen opens; 49.9 does not (ground far); ground within safeHeight opens at once; never without
     canDeploy; not a number: no;
  F3 whole jumps (vanilla free fall from the door, then the canopy): from 20 to 600 blocks over the ground the touchdown is
     soft, and from high it opens 50-52 blocks below the door;
  F4 source: the door arms (no pull there) and leaves the line without the cover; tickFall disarms on a hand pull, the
     ground, water, the pack off; uses canDeploy; looks down his own column; cleared on logout / death / dimension /
     stop; the countdown and the opening on the action bar; the lines in both languages;
  F5 mutants.
The old PC-6 tests stay as they were (tools/ai/test_t5_static_line.py, run with --quick here).
Run: python tools/ai/test_static_line_freefall.py
"""
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources/assets/radaraddon"
PURE = ["parachute/StaticLineMath.java", "parachute/ParachuteMath.java"]
SRC = ["parachute/StaticLineHooks.java", "parachute/StaticLineEvents.java", "parachute/StaticLineCableBlockEntity.java",
       "parachute/StaticLineTrail.java", "parachute/StaticLineFall.java", "client/StaticLineCableRenderer.java"]

HARNESS = r'''
import com.yourname.radaraddon.parachute.*;
public class FreeFallHarness {
  static void ok(boolean c, String n) { System.out.println((c ? "ok   " : "FAIL ") + n); }
  /** Height a round canopy pulled at {@code speed} needs to come under HARD_LANDING. */
  static double opening(double speed) {
    double[] s = ParachuteMath.start(0, -speed, 0, 0); double d = 0;
    for (int t = 1; t < 400; t++) { ParachuteMath.stepRound(s, 0, 0, t); d -= s[ParachuteMath.VY]; if (-s[ParachuteMath.VY] <= ParachuteMath.HARD_LANDING) return d; }
    return 1e9;
  }
  /** A whole jump: the door {@code h} over the ground. {opened at drop, touchdown sink} */
  static double[] jump(double h) {
    double v = 0, y = h, exit = h, last = h; boolean open = false; double[] s = null; int t = 0; double at = -1;
    for (int k = 0; k < 4000; k++) {
      if (!open) {
        v = (v - 0.08) * 0.98; y += v;
        if (y <= 0) return new double[] {at, -v};
        double speed = Math.max(0, last - y); last = y;
        if (StaticLineMath.opensFree(exit - y, y, speed, true)) { open = true; at = exit - y; s = ParachuteMath.start(0, v, 0, 0); }
      } else {
        ParachuteMath.stepRound(s, 0, 0, ++t); y += s[ParachuteMath.VY];
        if (y <= 0) return new double[] {at, -s[ParachuteMath.VY]};
      }
    }
    return new double[] {at, 99};
  }
  public static void main(String[] a) {
    // F1
    double worst = 1e9, at = 0;
    for (double v = 0.1; v <= 3.92; v += 0.02) { double spare = StaticLineMath.safeHeight(v) - opening(v); if (spare < worst) { worst = spare; at = v; } }
    ok(worst >= 2.0, "F1 safeHeight covers the opening at every fall speed: least spare " + worst + " at " + at);
    // F2
    ok(StaticLineMath.opensFree(50, 1e9, 2.2, true) && !StaticLineMath.opensFree(49.9, 1e9, 2.2, true), "F2 50 fallen opens, 49.9 not");
    ok(StaticLineMath.opensFree(5, StaticLineMath.safeHeight(0.6), 0.6, true) && !StaticLineMath.opensFree(5, StaticLineMath.safeHeight(0.6) + 0.5, 0.6, true),
        "F2 the ground within safeHeight opens at once");
    ok(!StaticLineMath.opensFree(80, 3, 2, false), "F2 never without canDeploy");
    ok(!StaticLineMath.opensFree(Double.NaN, Double.POSITIVE_INFINITY, 1, true) && !StaticLineMath.opensFree(10, Double.NaN, 1, true)
        && !StaticLineMath.opensFree(10, 40, Double.NaN, true), "F2 not a number: no");
    ok(StaticLineMath.FREEFALL == 50.0, "F2 FREEFALL 50 (the user's 50 blocks)");
    // F3
    boolean soft = true, high = true; StringBuilder log = new StringBuilder();
    for (double h : new double[] {20, 25, 30, 40, 50, 60, 80, 100, 150, 200, 300, 600}) {
      double[] r = jump(h); log.append(String.format(" %.0f:%.1f/%.2f", h, r[0], r[1]));
      if (r[1] > ParachuteMath.HARD_LANDING) soft = false;
      if (h >= 100 && (r[0] < 50 || r[0] > 52.5)) high = false;
    }
    ok(soft, "F3 soft touchdowns from 20 to 600 blocks:" + log);
    ok(high, "F3 from high it opens 50-52 below the door");
  }
}
'''


def javac():
    jc, jv = shutil.which("javac"), shutil.which("java")
    if not jc or not jv:
        raise SystemExit("javac / java not found")
    return jc, jv


def run_harness(srcs):
    jc, jv = javac()
    with tempfile.TemporaryDirectory(prefix="ffall-") as tmp:
        t = Path(tmp)
        pk = t / "src/com/yourname/radaraddon/parachute"
        pk.mkdir(parents=True)
        for rel in PURE:
            (pk / Path(rel).name).write_text(srcs[rel], encoding="utf-8")
        (t / "src/FreeFallHarness.java").write_text(HARNESS, encoding="utf-8")
        c = subprocess.run([jc, "-d", str(t / "out"), *map(str, (t / "src").rglob("*.java"))], capture_output=True, text=True)
        if c.returncode:
            print(c.stderr[-1200:])
            return {"F0 compiles": False}
        r = subprocess.run([jv, "-cp", str(t / "out"), "FreeFallHarness"], capture_output=True, text=True, timeout=120)
        out = {"F0 harness ran": r.returncode == 0}
        for line in r.stdout.splitlines():
            if line.startswith(("ok ", "FAIL ")):
                out[line[5:].split(":")[0].strip()] = line.startswith("ok")
                if line.startswith("FAIL") or "F3 soft" in line or "F1 " in line:
                    print("  " + line)
        return out


def code(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def body(text, sig):
    i = text.find(sig)
    if i < 0:
        return ""
    j = text.find("\n\t}\n", i)
    return text[i:j if j > 0 else len(text)]


def source_checks(S):
    S = {k: code(v) for k, v in S.items()}
    res = {}
    H, E = S["parachute/StaticLineHooks.java"], S["parachute/StaticLineEvents.java"]
    tk = body(H, "public static void tick(ServerPlayer p) {")
    op = tk[tk.find("StaticLineMath.opens("):]
    op = op[:op.find("return;")]
    res["F4 the door arms the pack (no pull there), the line left without its cover"] = (
        "ARMED.put(p.getUUID(), new StaticLineFall(level.dimension(), p.getY()));" in op and "ParachutePacks.pull" not in tk
        and "cable.hookToTrail(p.getUUID(), cable.along(snap), sill, level.getGameTime(), false);" in op and "radaraddon.static_line.exit" in op)
    tf = body(H, "public static void tickFall(ServerPlayer p) {")
    res["F4 tickFall disarms on a hand pull, the ground, water, lava, the pack off, another level"] = all(x in tf for x in (
        "p.isPassenger()", "p.onGround()", "p.isInWater()", "p.isInLava()", "!ParachutePacks.worn(p)", "!level.dimension().equals(f.dim)"))
    res["F4 tickFall opens by opensFree with canDeploy, the speed from his own heights"] = (
        "StaticLineMath.opensFree(drop, ground, speed, ParachuteItem.canDeploy(p))" in tf and "ParachutePacks.pull(p, true)" in tf
        and "speed = Math.max(0.0, f.lastY - y)" in tf and "f.lastY = y;" in tf and tf.index("ARMED.remove(p.getUUID());\n\t\t\tif (ParachutePacks.pull") > 0)
    gb = body(H, "static double groundBelow(")
    res["F4 the ground straight down his column, ships' decks too"] = "WorldShipRayClip.clip(level, feet, feet.add(0.0, -range, 0.0), -1L)" in gb
    res["F4 the countdown and the opening on the action bar"] = ("radaraddon.static_line.freefall" in tf and "radaraddon.static_line.auto_open" in tf
                                                                and "StaticLineMath.COUNT_STEP" in tf)
    res["F4 cleared on logout, death, dimension, stop; ticked every player tick"] = (
        E.count("StaticLineHooks.disarm(p);") == 3 and "StaticLineHooks.tickFall(p);" in E and "ARMED.clear();" in body(H, "public static void clear() {"))
    res["F4 the cover flag synced and drawn"] = ('t.putBoolean("C", tr.cover);' in S["parachute/StaticLineCableBlockEntity.java"]
                                                 and "!t.contains(\"C\") || t.getBoolean(\"C\")" in S["parachute/StaticLineCableBlockEntity.java"]
                                                 and "if (t.cover) {" in S["client/StaticLineCableRenderer.java"])
    decl = re.findall(r"^(?:public |final )*class (\w+)", S["parachute/StaticLineFall.java"], re.M)
    res["F4 StaticLineFall a top-level class"] = decl == ["StaticLineFall"]
    langs = {n: json.loads((RES / f"lang/{n}.json").read_text(encoding="utf-8")) for n in ("zh_cn", "en_us")}
    keys = ("radaraddon.static_line.exit", "radaraddon.static_line.freefall", "radaraddon.static_line.auto_open")
    res["F4 the new lines in zh_cn and en_us (counts as %s)"] = all(k in langs[n] for n in langs for k in keys) and all(
        "%s" in langs[n][k] for n in langs for k in keys[:2]) and "50" in langs["zh_cn"]["item.radaraddon.parachute.tip3"]
    return res


MUTANTS = [
    ("opens after 5 blocks", "parachute/StaticLineMath.java", "FREEFALL = 50.0;", "FREEFALL = 5.0;"),
    ("no ground floor", "parachute/StaticLineMath.java", "drop >= FREEFALL || groundBelow <= safeHeight(speed)", "drop >= FREEFALL"),
    ("too thin a margin", "parachute/StaticLineMath.java", "return 12.0 + 10.0 * Math.max(0.0, speed);", "return 4.0 + 6.0 * Math.max(0.0, speed);"),
    ("opens without canDeploy", "parachute/StaticLineMath.java", "return canDeploy && (drop", "return (drop"),
    ("the door pulls at once", "parachute/StaticLineHooks.java", "\t\t\tARMED.put(p.getUUID(), new StaticLineFall(level.dimension(), p.getY()));",
     "\t\t\tParachutePacks.pull(p, true);"),
    ("not disarmed on the ground", "parachute/StaticLineHooks.java", "p.isPassenger() || p.onGround() || p.isInWater()", "p.isPassenger() || p.isInWater()"),
    ("never disarmed on logout", "parachute/StaticLineEvents.java", "\t\t\tStaticLineHooks.unhook(p, null);\n\t\t\tStaticLineHooks.disarm(p);\n\t\t}\n\t}\n\n\t@SubscribeEvent\n\tpublic static void onDeath(",
     "\t\t\tStaticLineHooks.unhook(p, null);\n\t\t}\n\t}\n\n\t@SubscribeEvent\n\tpublic static void onDeath("),
    ("the cover left on an armed line", "parachute/StaticLineHooks.java", "sill, level.getGameTime(), false);", "sill, level.getGameTime(), true);"),
]


def all_checks(S):
    res = run_harness(S)
    res.update(source_checks(S))
    return res


def main():
    S = {k: (J / k).read_text(encoding="utf-8") for k in PURE + SRC}
    res = all_checks(S)
    fails = [k for k, v in res.items() if not v]
    caught = 0
    for name, rel, old, new in MUTANTS:
        if S[rel].count(old) != 1:
            print(f"FAIL F5 mutant anchor not found once: {name}")
            fails.append("F5 " + name)
            continue
        M = dict(S)
        M[rel] = S[rel].replace(old, new)
        if all(all_checks(M).values()):
            fails.append("F5 " + name)
            print(f"FAIL F5 mutant survived: {name}")
        else:
            caught += 1
    print(f"F5 mutants caught: {caught}/{len(MUTANTS)}")
    old = subprocess.run([sys.executable, str(ROOT / "tools/ai/test_t5_static_line.py"), "--quick"], capture_output=True, text=True, cwd=ROOT, timeout=1500)
    res["F6 test_t5_static_line --quick (unchanged) passes"] = old.returncode == 0
    print("  test_t5_static_line --quick:", (old.stdout.strip().splitlines() or [""])[-1])
    fails = [k for k, v in res.items() if not v] + [f for f in fails if f.startswith("F5")]
    for k in sorted(res):
        print(("ok   " if res[k] else "FAIL ") + k)
    total = len(res) + len(MUTANTS)
    print(f"{total - len(fails)}/{total} passed")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
