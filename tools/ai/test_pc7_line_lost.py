#!/usr/bin/env python3
"""PC-7 fix (CREW 11-18 PA-3, TK-019 7c): a hooked NPC whose static line is lost in the air outside the aircraft - its cable
gone (the aircraft deleted in flight: K4), the cable's ship gone, the cable's chunk not there - has his pack armed as at the
door, instead of tickHooked letting him off the line with nothing to open (he fell 70 blocks without a canopy).
  1  the rule NpcJumpRules.armsOnLostLine through javac: out of the door - armed; still in the aircraft when it is deleted
     (nothing under him) - armed; on the floor, mid-hop over the floor, riding, a pack that cannot open, the line not
     lost - not; the EXIT_CLEAR edge;
  2  the glue on the comment-stripped NpcParachutes: lineLostInAir runs before the (pinned) ticking / deckAfterExit /
     tickHooked lines and skips them once armed; what counts as lost; the cabin floor looked for only when not out of the
     door; armed by forget -> armAgain -> save(PHASE_ARMED) (forgotten first, or tickHooked would let him go and drop the
     arming with him);
  3  mutants, each must fail a check here;
  4  the PC-6 / PC-7 / PA-2 tests unchanged still pass (tickHooked is not touched).
Run: python tools/ai/test_pc7_line_lost.py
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
    text = re.sub(r"//[^\n]*", "", text)
    return re.sub(r"[ \t]+\n", "\n", text)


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
import com.yourname.radaraddon.parachute.NpcJumpRules;
public class LostHarness {
  static void ok(boolean c, String n) { System.out.println((c ? "ok   " : "FAIL ") + n); }
  static boolean r(boolean lost, boolean ground, boolean riding, boolean open, boolean exited, double below) {
    return NpcJumpRules.armsOnLostLine(lost, ground, riding, open, exited, below);
  }
  public static void main(String[] a) {
    double inf = Double.POSITIVE_INFINITY, c = NpcJumpRules.EXIT_CLEAR;
    ok(r(true, false, false, true, true, 1.0), "out of the door, the line lost: armed (even over something near: he is out)");
    ok(r(true, false, false, true, false, inf), "still in the aircraft when it is deleted (nothing under him): armed");
    ok(!r(true, true, false, true, true, inf), "on the floor or a deck: not armed");
    ok(!r(true, false, false, true, false, 1.2), "mid-hop over the cabin floor, the cable broken: not armed");
    ok(!r(true, false, true, true, true, inf), "riding (a carrier): not armed");
    ok(!r(true, false, false, false, true, inf), "a pack that cannot open (none, used up): not armed");
    ok(!r(false, false, false, true, true, inf), "the line not lost: not armed here");
    ok(!r(true, false, false, true, false, c) && r(true, false, false, true, false, c + 0.01), "the EXIT_CLEAR edge: more than it");
  }
}
'''


def harness(S):
    jc, jv = shutil.which("javac"), shutil.which("java")
    if not jc or not jv:
        raise SystemExit("javac / java not found")
    with tempfile.TemporaryDirectory(prefix="pc7lost-") as tmp:
        t = Path(tmp)
        pk = t / "src/com/yourname/radaraddon/parachute"
        pk.mkdir(parents=True)
        for rel in PURE:
            (pk / Path(rel).name).write_text(S[rel], encoding="utf-8")
        (t / "src/LostHarness.java").write_text(HARNESS, encoding="utf-8")
        c = subprocess.run([jc, "-d", str(t / "out"), *map(str, (t / "src").rglob("*.java"))], capture_output=True, text=True)
        if c.returncode:
            return {"1 the pure classes compile": False}
        r = subprocess.run([jv, "-cp", str(t / "out"), "LostHarness"], capture_output=True, text=True, timeout=60)
        out = {"1 harness ran": r.returncode == 0}
        for line in r.stdout.splitlines():
            if line.startswith(("ok ", "FAIL ")):
                out["1 " + line[5:].split(" (")[0].strip()] = line.startswith("ok")
        return out


def glue(S):
    np = code(S[NP])
    lt, ll = body(np, "public static void onLevelTick("), body(np, "static boolean lineLostInAir(")
    return {
        "2 lineLostInAir runs before the pinned ticking / deckAfterExit / tickHooked lines, and skips them once armed": (
            lt.count("lineLostInAir(") == 1
            and order(lt, "forget(level.getServer(), id);", "if (lineLostInAir(mob, ref, level)) {\n\t\t\t\tcontinue;\n\t\t\t}",
                      "if (ticking(level, mob)) {\n\t\t\t\tdeckAfterExit(mob, ref, level);\n\t\t\t\ttickHooked(mob, ref, level);")),
        "2 never on a deck, riding, or frozen; ticking is its own check": (
            "if (mob.onGround() || mob.isPassenger() || !ticking(level, mob)) {\n\t\t\treturn false;" in ll),
        "2 lost: the cable's chunk not there, its block entity not a cable, or its shipyard with no ship": (
            "level.getChunkSource().getChunkNow(ref.cable.getX() >> 4, ref.cable.getZ() >> 4) == null" in ll
            and "!(level.getBlockEntity(ref.cable) instanceof StaticLineCableBlockEntity)" in ll
            and "VsPhysics.shipAt(level, ref.cable) == null && VsPhysics.isShipyardBlock(level, ref.cable)" in ll),
        "2 the floor looked for only when not out of the door; the rule with a pack worn and free to open": (
            "double below = ref.exited ? Double.POSITIVE_INFINITY : StaticLineHooks.groundBelow(level, mob.position(), NpcJumpRules.EXIT_CLEAR + 1.0);" in ll
            and "NpcJumpRules.armsOnLostLine(true, mob.onGround(), mob.isPassenger(), ParachutePacks.worn(mob) && ParachuteItem.canDeploy(mob),\n\t\t\t\tref.exited, below)" in ll),
        "2 armed: forgotten off the line first, then armAgain from the exit height, then saved armed": (
            order(ll, "forget(level.getServer(), mob.getUUID());", "armAgain(mob, level, exitY);",
                  "save(mob, NpcJumpRules.PHASE_ARMED, level.dimension(), ref.cable, exitY);", "return true;")
            and "double exitY = Double.isFinite(ref.exitY) ? Math.max(ref.exitY, mob.getY()) : mob.getY();" in ll),
    }


MUTANTS = [
    ("no pre-step", NP, "\t\t\tif (lineLostInAir(mob, ref, level)) {\n\t\t\t\tcontinue;                                   // armed: off the line, falling free\n\t\t\t}\n", ""),
    ("armed on the floor", RULES, "return lost && !onGround && !riding", "return lost && !riding"),
    ("armed in the cabin", RULES, "(exited || groundBelow > EXIT_CLEAR)", "(true)"),
    ("armed with a pack that cannot open", RULES, "&& canOpen &&", "&&"),
    ("the ship gone not counted", NP, "\n\t\t\t\t|| VsPhysics.shipAt(level, ref.cable) == null && VsPhysics.isShipyardBlock(level, ref.cable);\n\t\tif (!lost) {",
     ";\n\t\tif (!lost) {"),
    ("armed but left on the line", NP, "\t\tforget(level.getServer(), mob.getUUID());\n\t\tarmAgain(mob, level, exitY);", "\t\tarmAgain(mob, level, exitY);"),
    ("not saved armed", NP, "\t\tsave(mob, NpcJumpRules.PHASE_ARMED, level.dimension(), ref.cable, exitY);\n\t\treturn true;", "\t\treturn true;"),
]


def checks(S):
    res = harness(S)
    res.update(glue(S))
    return res


def main():
    S = {rel: rd(rel) for rel in PURE + [NP]}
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
    for t, args in (("test_pc7_npc_parachute.py", ["--quick"]), ("test_pc7_dive_exit.py", []), ("test_pa2_hook_at_door.py", []),
                    ("test_static_line_freefall.py", [])):
        r = subprocess.run([sys.executable, str(ROOT / "tools/ai" / t), *args], capture_output=True, text=True, timeout=3000)
        last = (r.stdout.strip().splitlines() or ["?"])[-1]
        res[f"4 {t} unchanged passes ({last})"] = r.returncode == 0
    bad = [k for k, v in res.items() if not v]
    for k, v in res.items():
        print(("ok   " if v else "FAIL ") + k)
    print(f"{len(res) - len(bad)}/{len(res)} passed")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
