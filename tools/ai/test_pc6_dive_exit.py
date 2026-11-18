#!/usr/bin/env python3
"""PC-6 fix (user 11-18, after PC-7's NPC one, feat/pc7-dive-exit): a player's static line arms on a dive out of the door.
StaticLineHooks.tick: his first tick in the air with nothing under him within NpcJumpRules.EXIT_CLEAR is his exit height
(StaticLineRef.exitY, cleared on a deck); how far under the door he counts is NpcJumpRules.belowAfterExit - the more of the
cable frame's drop and his world drop since. The PC-6 tests keep their pinned lines (the opens(...) call, the arming) as they
were; behaviour is asserted here.
  1  the real rules through javac (StaticLineMath.opens, NpcJumpRules.belowAfterExit) on a player leaving a door 1.5 blocks
     from the snap: the aircraft diving faster than he falls - with the fix the line arms, with the frame alone it never does
     and he comes off at FAR; level and climbing - the same tick as before; a hop in the cabin of a diving aircraft (the floor
     under him, so no exit height) - never;
  2  the glue on the comment-stripped source: exit height taken only with nothing under him, cleared on a deck, belowDeck by
     belowAfterExit, the pinned opens(...) call kept;
  3  mutants, each must fail a check here;
  4  the PC-6 / PC-7 tests (unchanged) still pass.
The harness has no VS drag. In real VS (tools/ai/pc7/realvs/README.md, 11-18) a player who stood on the deck is dragged
with the aircraft for 20 ticks after he leaves it, and the old rule armed in the dive too; it failed when his deck was
never recorded (hooked and out in the same tick). The fix arms in both.
Run: python tools/ai/test_pc6_dive_exit.py
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
H, RULES = "parachute/StaticLineHooks.java", "parachute/NpcJumpRules.java"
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


HARNESS = r'''
import com.yourname.radaraddon.parachute.*;
public class PlayerDiveHarness {
  /**
   * StaticLineHooks.tick's decision, tick by tick from the door: he leaves at rest, gravity 0.08, drag 0.98; the sill at
   * y 0 goes y = -acc t^2 / 2; the snap 1.5 blocks in. {@code floor}: a floor under him the whole time (a hop in the cabin:
   * up 0.42 first) - no exit height is ever taken. First tick the line arms, -(tick) it comes off at FAR, 0 neither.
   */
  static int run(double acc, boolean fix, boolean floor) {
    double y = 0, v = floor ? 0.42 : 0, exitY = Double.NaN;
    for (int t = 1; t <= 200; t++) {
      v = (v - 0.08) * 0.98;
      y += v;
      double plane = -0.5 * acc * t * t;
      if (floor && y <= plane) return 0;                       // back on the floor: no jump
      boolean nothingUnder = !floor;
      if (fix && Double.isNaN(exitY) && nothingUnder) exitY = y;
      double inFrame = plane - y;
      double below = fix ? NpcJumpRules.belowAfterExit(inFrame, exitY, y) : inFrame;
      double dist = floor ? 2.0 : 1.5 + Math.abs(y - plane);
      if (StaticLineMath.unhooks(dist, false, false)) return -t;
      if (StaticLineMath.opens(dist, t, below, true, false)) return t;
    }
    return 0;
  }
  static void ok(boolean c, String n) { System.out.println((c ? "ok   " : "FAIL ") + n); }
  public static void main(String[] a) {
    int dOld = run(0.16, false, false), dNew = run(0.16, true, false), lOld = run(0, false, false), lNew = run(0, true, false);
    int cOld = run(-0.05, false, false), cNew = run(-0.05, true, false), hop = run(0.16, true, true);
    System.out.println("  dive old " + dOld + " new " + dNew + " | level " + lOld + " / " + lNew + " | climb " + cOld + " / " + cNew + " | cabin hop in a dive " + hop);
    ok(dOld < 0, "player dive, the frame alone: never arms, off at FAR (" + dOld + ")");
    ok(dNew > 0 && dNew < 20, "player dive with the world's fall: the line arms within a second (" + dNew + ")");
    ok(lOld > 0 && lNew == lOld, "player level: the same tick as before (" + lNew + ")");
    ok(cOld > 0 && cNew == cOld, "player climbing: the same tick as before (" + cNew + ")");
    ok(hop == 0, "a hop in the cabin of a diving aircraft (floor under him, no exit height): never arms (" + hop + ")");
  }
}
'''


def harness(S):
    jc, jv = shutil.which("javac"), shutil.which("java")
    if not jc or not jv:
        raise SystemExit("javac / java not found")
    with tempfile.TemporaryDirectory(prefix="pc6dive-") as tmp:
        t = Path(tmp)
        pk = t / "src/com/yourname/radaraddon/parachute"
        pk.mkdir(parents=True)
        for rel in PURE:
            (pk / Path(rel).name).write_text(S[rel], encoding="utf-8")
        (t / "src/PlayerDiveHarness.java").write_text(HARNESS, encoding="utf-8")
        c = subprocess.run([jc, "-d", str(t / "out"), *map(str, (t / "src").rglob("*.java"))], capture_output=True, text=True)
        if c.returncode:
            return {"1 the pure classes compile": False}
        r = subprocess.run([jv, "-cp", str(t / "out"), "PlayerDiveHarness"], capture_output=True, text=True, timeout=60)
        out = {"1 harness ran": r.returncode == 0}
        for line in r.stdout.splitlines():
            if line.startswith("  "):
                print(line)
            if line.startswith(("ok ", "FAIL ")):
                out["1 " + line[5:].split(" (")[0].strip()] = line.startswith("ok")
        return out


def glue(S):
    tk = body(code(S[H]), "public static void tick(ServerPlayer p) {")
    on_deck = tk[tk.find("if (p.onGround()) {"):tk.find("if (StaticLineMath.unhooks(")]
    return {
        "2 on a deck: the exit height goes; in the air with nothing under him within EXIT_CLEAR: taken once": (
            "ref.deck = feet;\n\t\t\tref.airborne = 0;\n\t\t\tref.exitY = Double.NaN;" in on_deck
            and "if (Double.isNaN(ref.exitY) && groundBelow(level, p.position(), NpcJumpRules.EXIT_CLEAR + 1.0) > NpcJumpRules.EXIT_CLEAR) {\n\t\t\t\tref.exitY = p.getY();" in on_deck),
        "2 belowDeck is NpcJumpRules.belowAfterExit of the frame's drop, the exit height and his height": (
            "double belowDeck = NpcJumpRules.belowAfterExit(ref.deck == null ? 0.0 : ref.deck.y - feet.y, ref.exitY, p.getY());" in tk),
        "2 the PC-6 pinned call is kept: opens(dist, airborne, belowDeck, canDeploy, onCableShip)": (
            "StaticLineMath.opens(dist, ref.airborne, belowDeck, ParachuteItem.canDeploy(p), onCableShip)" in tk),
    }


MUTANTS = [
    ("the frame alone again", H, "NpcJumpRules.belowAfterExit(ref.deck == null ? 0.0 : ref.deck.y - feet.y, ref.exitY, p.getY())",
     "(ref.deck == null ? 0.0 : ref.deck.y - feet.y)"),
    ("exit height kept on a deck", H, "\t\t\tref.airborne = 0;\n\t\t\tref.exitY = Double.NaN;\n", "\t\t\tref.airborne = 0;\n"),
    ("exit height taken over the cabin floor", H,
     "if (Double.isNaN(ref.exitY) && groundBelow(level, p.position(), NpcJumpRules.EXIT_CLEAR + 1.0) > NpcJumpRules.EXIT_CLEAR) {",
     "if (Double.isNaN(ref.exitY)) {"),
    ("exit height re-taken every tick", H,
     "if (Double.isNaN(ref.exitY) && groundBelow(", "if (groundBelow("),
    ("the rule: the frame alone", RULES, "return Math.max(belowInFrame, exitY - y);", "return belowInFrame;"),
]


def checks(S):
    res = harness(S)
    res.update(glue(S))
    return res


def main():
    S = {rel: rd(rel) for rel in PURE + [H]}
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
    for t in ("test_t5_static_line.py", "test_static_line_freefall.py", "test_parachute.py", "test_pc7_npc_parachute.py",
              "test_pc7_dive_exit.py", "test_pa2_hook_at_door.py"):
        r = subprocess.run([sys.executable, str(ROOT / "tools/ai" / t)], capture_output=True, text=True, timeout=3000)
        last = (r.stdout.strip().splitlines() or ["?"])[-1]
        res[f"4 {t} unchanged passes ({last})"] = r.returncode == 0
    bad = [k for k, v in res.items() if not v]
    for k, v in res.items():
        print(("ok   " if v else "FAIL ") + k)
    print(f"{len(res) - len(bad)}/{len(res)} passed")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
