#!/usr/bin/env python3
"""PC-7 fix (11-18, from the PA-2 dive run tools/ai/para/logs/pa2-jump-descend-dive-on-exit.txt on feat/para-p2-jump): out of
the door, the static line arms on his fall in the world as well as under the deck in the aircraft's frame.
  1  the pure rules through javac (StaticLineMath, NpcJumpRules) on a jumper leaving a door 1.5 blocks from the snap:
     the aircraft diving faster than he falls - with the fix the line arms, with the frame alone it never does and he
     comes off at FAR; level and climbing - the same tick with and without the fix; not out yet - the frame alone;
  2  the glue on the comment-stripped source: the pre-step before tickHooked, its reset, the raise only upward;
  3  mutants, each must fail a check here (pure ones through the harness);
  4  the PC-7 test (--quick) and the PA-2 P1 test unchanged still pass (the latter pins tickHooked: it is not touched).
Run: python tools/ai/test_pc7_dive_exit.py
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
NP, RULES = "parachute/NpcParachutes.java", "parachute/NpcJumpRules.java"
PURE = ["parachute/StaticLineMath.java", RULES]


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


def code(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def body(text, sig):
    i = text.find(sig)
    if i < 0:
        return ""
    j = text.find("\n\t}\n", i)
    return text[i:j if j > 0 else len(text)]


def order(text, *parts):
    idx = [text.find(p) for p in parts]
    return all(i >= 0 for i in idx) and idx == sorted(idx)


HARNESS = r'''
import com.yourname.radaraddon.parachute.*;
public class DiveHarness {
  /**
   * Ticks from the door: he leaves at rest (its speed taken, then its own), gravity 0.08, drag 0.98; the aircraft's sill
   * at y 0 goes y = -acc t^2 / 2 (acc > 0.08: down faster than he falls). The snap 1.5 blocks in. Out at tick 1, his exit
   * height taken a tick late (the pre-step runs before tickHooked). First ARM tick, or -(tick) of an UNHOOK, 0: neither.
   */
  static int run(double acc, boolean fix) {
    double y = 0, v = 0, exitY = Double.NaN;
    for (int t = 1; t <= 200; t++) {
      v = (v - 0.08) * 0.98;
      y += v;
      double plane = -0.5 * acc * t * t, inFrame = plane - y;
      if (t >= 2 && Double.isNaN(exitY)) exitY = y;
      double below = fix ? NpcJumpRules.belowAfterExit(inFrame, exitY, y) : NpcJumpRules.belowDeck(true, 0.0, y - plane, false);
      double dist = 1.5 + Math.abs(y - plane);
      int act = NpcJumpRules.hooked(true, false, dist, false, t, below, true, NpcJumpRules.onCableShip(false, t));
      if (act == NpcJumpRules.ARM) return t;
      if (act == NpcJumpRules.UNHOOK) return -t;
    }
    return 0;
  }
  static void ok(boolean c, String n) { System.out.println((c ? "ok   " : "FAIL ") + n); }
  public static void main(String[] a) {
    int dOld = run(0.16, false), dNew = run(0.16, true), lOld = run(0, false), lNew = run(0, true), cOld = run(-0.05, false), cNew = run(-0.05, true);
    System.out.println("  dive old " + dOld + " new " + dNew + " | level old " + lOld + " new " + lNew + " | climb old " + cOld + " new " + cNew);
    ok(dOld < 0, "dive, the frame alone: never arms, comes off at FAR (the PA-2 death) (" + dOld + ")");
    ok(dNew > 0 && dNew < 20, "dive, with the world's fall: the line arms within a second (" + dNew + ")");
    ok(lOld > 0 && lNew == lOld, "level: the same tick as before (" + lNew + ")");
    ok(cOld > 0 && cNew == cOld, "climbing: the same tick as before (" + cNew + ")");
    ok(NpcJumpRules.belowAfterExit(-2.0, Double.NaN, 5.0) == -2.0 && NpcJumpRules.belowAfterExit(1.0, 5.0, Double.NaN) == 1.0,
       "not out of the aircraft yet (no exit height) or no height: the frame alone");
    ok(NpcJumpRules.belowAfterExit(-2.0, 10.0, 7.0) == 3.0 && NpcJumpRules.belowAfterExit(4.0, 10.0, 7.0) == 4.0, "the more of the two");
  }
}
'''


def harness(S):
    jc, jv = shutil.which("javac"), shutil.which("java")
    if not jc or not jv:
        raise SystemExit("javac / java not found")
    with tempfile.TemporaryDirectory(prefix="pc7dive-") as tmp:
        t = Path(tmp)
        pk = t / "src/com/yourname/radaraddon/parachute"
        pk.mkdir(parents=True)
        for rel in PURE:
            (pk / Path(rel).name).write_text(S[rel], encoding="utf-8")
        (t / "src/DiveHarness.java").write_text(HARNESS, encoding="utf-8")
        c = subprocess.run([jc, "-d", str(t / "out"), *map(str, (t / "src").rglob("*.java"))], capture_output=True, text=True)
        if c.returncode:
            return {"1 the pure classes compile": False}
        r = subprocess.run([jv, "-cp", str(t / "out"), "DiveHarness"], capture_output=True, text=True, timeout=60)
        out = {"1 harness ran": r.returncode == 0}
        for line in r.stdout.splitlines():
            if line.startswith("  "):
                print(line)
            if line.startswith(("ok ", "FAIL ")):
                out["1 " + line[5:].split(" (")[0].strip()] = line.startswith("ok")
        return out


def glue(S):
    np = code(S[NP])
    lt, pre = body(np, "public static void onLevelTick("), body(np, "static void deckAfterExit(")
    ref = code(S["parachute/StaticLineRef.java"])
    return {
        "2 the pre-step runs right before tickHooked, under the same ticking check": (
            "if (ticking(level, mob)) {\n\t\t\t\tdeckAfterExit(mob, ref, level);\n\t\t\t\ttickHooked(mob, ref, level);" in lt
            and lt.count("deckAfterExit(") == 1),
        "2 not out (or on a deck): the exit height goes; first tick out: taken": (
            "if (!ref.exited || mob.onGround()) {\n\t\t\tref.exitY = Double.NaN;\n\t\t\treturn;" in pre
            and "if (Double.isNaN(ref.exitY)) {\n\t\t\tref.exitY = mob.getY();" in pre and "public double exitY = Double.NaN;" in ref),
        "2 his feet in the cable's frame as tickHooked takes them; the deck only raised, by NpcJumpRules.belowAfterExit": (
            "VsPhysics.pointToLocal(ship, mob.position(), false)" in pre and "VsPhysics.shipAt(level, ref.cable)" in pre
            and "NpcJumpRules.belowAfterExit(inFrame, ref.exitY, mob.getY())" in pre and "if (below > inFrame) {" in pre
            and "ref.deck = new Vec3(ref.deck.x, feet.y + below, ref.deck.z);" in pre),
    }


MUTANTS = [
    ("no pre-step", NP, "\t\t\t\tdeckAfterExit(mob, ref, level);\n", ""),
    ("exit height never cleared", NP, "\t\t\tref.exitY = Double.NaN;\n\t\t\treturn;", "\t\t\treturn;"),
    ("the deck lowered too", NP, "if (below > inFrame) {", "if (below != inFrame) {"),
    ("the frame alone", RULES, "return Math.max(belowInFrame, exitY - y);", "return belowInFrame;"),
    ("the world alone", RULES, "return Math.max(belowInFrame, exitY - y);", "return exitY - y;"),
    ("the world counted before the exit", RULES, "if (!Double.isFinite(exitY) || !Double.isFinite(y)) {\n\t\t\treturn belowInFrame;",
     "if (!Double.isFinite(y)) {\n\t\t\treturn belowInFrame;"),
]


def checks(S):
    res = harness(S)
    res.update(glue(S))
    return res


def main():
    S = {rel: rd(rel) for rel in PURE + [NP, "parachute/StaticLineRef.java"]}
    res = checks(S)
    caught = []
    for name, rel, a, b in MUTANTS:
        if S[rel].count(a) != 1:
            res[f"3 mutant anchor unique: {name} ({S[rel].count(a)})"] = False
            continue
        m = dict(S)
        m[rel] = S[rel].replace(a, b)
        caught.append(not all(checks(m).values()))
        if not caught[-1]:
            print("  mutant missed:", name)
    res[f"3 mutants caught {sum(caught)}/{len(MUTANTS)}"] = len(caught) == len(MUTANTS) and all(caught)
    for t, args in (("test_pc7_npc_parachute.py", ["--quick"]), ("test_pa2_hook_at_door.py", [])):
        r = subprocess.run([sys.executable, str(ROOT / "tools/ai" / t), *args], capture_output=True, text=True, timeout=1800)
        last = (r.stdout.strip().splitlines() or ["?"])[-1]
        res[f"4 {t} unchanged passes ({last})"] = r.returncode == 0
    bad = [k for k, v in res.items() if not v]
    for k, v in res.items():
        print(("ok   " if v else "FAIL ") + k)
    print(f"{len(res) - len(bad)}/{len(res)} passed")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
