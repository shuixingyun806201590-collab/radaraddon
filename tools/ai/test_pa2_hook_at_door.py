#!/usr/bin/env python3
"""PA-2 P1 (docs/ai/tasks/2026-11-17-para-p2-jump.md section 0, user 11-17 plan A): NpcParachutes.hookAtDoor.
  1  the pure rules through javac (StaticLineMath, NpcJumpRules): a jumper put one block out of the door and falling -
     hooked at the door (deck = the sill, on the ship this tick) the line arms; hooked plainly (deck unknown, never seen on
     the ship) it never arms and comes off at StaticLineMath.FAR - the reason for the call;
  2  the glue on the comment-stripped source: refusals before hook (a player, a sill not finite), hook's own refusals
     through hook itself, then the three notes on the ref; hook and tickHooked unchanged since the base;
  3  mutants: each must fail a check here;
  4  the PC-7 test, unchanged, still passes (--quick there: its own harness, source checks and mutants).
Run: python tools/ai/test_pa2_hook_at_door.py
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
BASE = "a614559e3"
NP = "parachute/NpcParachutes.java"
PURE = ["parachute/StaticLineMath.java", "parachute/NpcJumpRules.java"]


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
public class DoorHarness {
  /** First tick (1..) that hooked() gives want, falling from the sill out of the door; -1 if never within 200 ticks. */
  static int first(int want, boolean deckKnown, long onShipAt) {
    for (int t = 1; t <= 200; t++) {
      double fall = 0.04 * t * t, feetY = -fall, dist = 1.5 + fall;   // the sill at y 0, the snap 1.5 blocks in
      boolean onShip = NpcJumpRules.onCableShip(false, t - onShipAt);
      double below = NpcJumpRules.belowDeck(deckKnown, 0.0, feetY, false);
      int act = NpcJumpRules.hooked(true, false, dist, false, t, below, true, onShip);
      if (act == want) return t;
      if (act != NpcJumpRules.KEEP) return -1;
    }
    return -1;
  }
  public static void main(String[] a) {
    int door = first(NpcJumpRules.ARM, true, 0L);
    int plainArm = first(NpcJumpRules.ARM, false, Long.MIN_VALUE / 2);
    int plainOff = first(NpcJumpRules.UNHOOK, false, Long.MIN_VALUE / 2);
    System.out.println("door " + door + " plainArm " + plainArm + " plainOff " + plainOff);
    System.out.println((door > NpcJumpRules.SHIP_GRACE && door < 20 ? "ok   " : "FAIL ")
        + "hooked at the door, the line arms once off the ship (tick " + door + ")");
    System.out.println((plainArm < 0 && plainOff > 0 ? "ok   " : "FAIL ")
        + "hooked plainly out of the door, it never arms and comes off at FAR (tick " + plainOff + ")");
  }
}
'''


def harness():
    jc, jv = shutil.which("javac"), shutil.which("java")
    if not jc or not jv:
        raise SystemExit("javac / java not found")
    with tempfile.TemporaryDirectory(prefix="pa2door-") as tmp:
        t = Path(tmp)
        pk = t / "src/com/yourname/radaraddon/parachute"
        pk.mkdir(parents=True)
        for rel in PURE:
            (pk / Path(rel).name).write_text(rd(rel), encoding="utf-8")
        (t / "src/DoorHarness.java").write_text(HARNESS, encoding="utf-8")
        c = subprocess.run([jc, "-d", str(t / "out"), *map(str, (t / "src").rglob("*.java"))], capture_output=True, text=True)
        if c.returncode:
            print(c.stdout + c.stderr)
            return {"1 the pure classes compile": False}
        r = subprocess.run([jv, "-cp", str(t / "out"), "DoorHarness"], capture_output=True, text=True, timeout=60)
        print("  " + r.stdout.splitlines()[0] if r.stdout else "  (no output)")
        out = {"1 harness ran": r.returncode == 0}
        for line in r.stdout.splitlines():
            if line.startswith(("ok ", "FAIL ")):
                out["1 " + line[5:].split(" (")[0].strip()] = line.startswith("ok")
        return out


def base(rel):
    r = subprocess.run(["git", "-C", str(ROOT), "show", f"{BASE}:src/main/java/com/yourname/radaraddon/{rel}"], capture_output=True, text=True)
    return r.stdout if r.returncode == 0 else None


def glue(np, old):
    s = code(np)
    hd = body(s, "public static boolean hookAtDoor(")
    res = {
        "2 hookAtDoor(LivingEntity, StaticLineCableBlockEntity, Vec3) is public static boolean":
            "public static boolean hookAtDoor(LivingEntity mob, StaticLineCableBlockEntity cable, Vec3 sillLocal) {" in s,
        "2 refused before anything changes: a player, no sill, a sill not finite, then whatever hook refuses":
            all(x in hd for x in ("mob instanceof Player", "sillLocal == null", "!Double.isFinite(sillLocal.x)", "!Double.isFinite(sillLocal.y)",
                                  "!Double.isFinite(sillLocal.z)"))
            and order(hd, "mob instanceof Player", "!hook(mob, cable)", "return false;", "HOOKED.get(mob.getUUID())"),
        "2 then the deck he stood on, on the ship this tick, not airborne":
            order(hd, "HOOKED.get(mob.getUUID())", "ref.deck = sillLocal;")
            and "ref.onShipAt = ((ServerLevel) mob.level()).getGameTime();" in hd and "ref.airborne = 0;" in hd
            and hd.rstrip().endswith("return true;"),
        "2 nothing else on the ref (exited, resumedInAir, the cable's hook: hook's own)":
            not any(x in hd for x in ("ref.exited", "ref.resumedInAir", "addHook(", "save(", "HOOKED.put(")),
    }
    if old is not None:
        o = code(old)
        res["2 hook unchanged since " + BASE] = body(s, "public static boolean hook(") == body(o, "public static boolean hook(")
        res["2 tickHooked unchanged since " + BASE] = body(s, "static void tickHooked(") == body(o, "static void tickHooked(")
    return res


MUTANTS = [
    ("the sill not noted", "\t\tref.deck = sillLocal;\n", ""),
    ("not on the ship this tick", "\t\tref.onShipAt = ((ServerLevel) mob.level()).getGameTime();\n", ""),
    ("airborne count kept", "getGameTime();\n\t\tref.airborne = 0;\n", "getGameTime();\n"),
    ("a player let through", "mob instanceof Player || sillLocal == null", "sillLocal == null"),
    ("a sill not finite let through", "\n\t\t\t\t|| !Double.isFinite(sillLocal.x) || !Double.isFinite(sillLocal.y) || !Double.isFinite(sillLocal.z)", ""),
]


def main():
    np, old = rd(NP), base(NP)
    res = harness()
    res.update(glue(np, old))
    if old is None:
        res["0 the base " + BASE + " is in this checkout"] = False
    caught = []
    for name, a, b in MUTANTS:
        if np.count(a) != 1:
            res[f"3 mutant anchor unique: {name} ({np.count(a)})"] = False
            continue
        caught.append(not all(glue(np.replace(a, b), old).values()))
        if not caught[-1]:
            print("  mutant missed:", name)
    res[f"3 mutants caught {sum(caught)}/{len(MUTANTS)}"] = len(caught) == len(MUTANTS) and all(caught)
    r = subprocess.run([sys.executable, str(ROOT / "tools/ai/test_pc7_npc_parachute.py"), "--quick"], capture_output=True, text=True, timeout=1800)
    last = (r.stdout.strip().splitlines() or ["?"])[-1]
    res[f"4 test_pc7_npc_parachute.py --quick unchanged passes ({last})"] = r.returncode == 0
    bad = [k for k, v in res.items() if not v]
    for k, v in res.items():
        print(("ok   " if v else "FAIL ") + k)
    print(f"{len(res) - len(bad)}/{len(res)} passed")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
