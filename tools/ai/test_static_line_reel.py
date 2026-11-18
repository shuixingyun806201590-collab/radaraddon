#!/usr/bin/env python3
"""User 11-18 ("那个线缆都被他们拉扯到飞机外了"; choice: reel back once the canopy is open): a used static line trailing from
the door is reeled back to the cable by itself - once its jumper is under his canopy, or StaticLineMath.REEL_AFTER after
the jump if he never is - over REEL_TICKS, its end (and the cover) sliding back along it, then gone.
  1  the rule through javac (StaticLineMath.reelNow, lineLeft): under the canopy - now; not yet - not before REEL_AFTER;
     how much line is left: all before, none after REEL_TICKS, never growing, eased;
  2  the glue on the comment-stripped source: the line keeps its jumper (hookToTrail's id, the callers' pinned text not
     touched); the server starts the reel when the jumper rides a ParachuteEntity, drops the line REEL_TICKS later, keeps
     the TRAIL_TICKS limit; the reel's start synced ("R") both ways; the renderer draws only what is left, the cover at
     its end;
  3  mutants, each must fail a check here;
  4  the PC-6 / PC-7 tests unchanged still pass.
Run: python tools/ai/test_static_line_reel.py
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
MATH, TRAIL, BE, R = ("parachute/StaticLineMath.java", "parachute/StaticLineTrail.java", "parachute/StaticLineCableBlockEntity.java",
                      "client/StaticLineCableRenderer.java")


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


HARNESS = r'''
import com.yourname.radaraddon.parachute.StaticLineMath;
public class ReelHarness {
  static void ok(boolean c, String n) { System.out.println((c ? "ok   " : "FAIL ") + n); }
  public static void main(String[] a) {
    int A = StaticLineMath.REEL_AFTER, T = StaticLineMath.REEL_TICKS;
    ok(T > 0 && T <= 60 && A > T, "REEL_TICKS within 3 s, REEL_AFTER longer (" + T + ", " + A + ")");
    ok(StaticLineMath.reelNow(1000, 1001, true), "under his canopy: reeling now");
    ok(!StaticLineMath.reelNow(1000, 1000 + A - 1, false), "not under a canopy yet: not before REEL_AFTER");
    ok(StaticLineMath.reelNow(1000, 1000 + A, false), "never under a canopy: at REEL_AFTER");
    long r = 5000;
    ok(StaticLineMath.lineLeft(4000, Long.MIN_VALUE) == 1.0, "not reeling: all of it");
    ok(StaticLineMath.lineLeft(r - 3, r) == 1.0 && StaticLineMath.lineLeft(r, r) == 1.0, "before and at the start: all of it");
    ok(StaticLineMath.lineLeft(r + T, r) == 0.0 && StaticLineMath.lineLeft(r + T + 50, r) == 0.0, "after REEL_TICKS: none");
    double prev = 1.0, maxStep = 0; boolean down = true;
    for (int i = 1; i <= T * 10; i++) {
      double x = StaticLineMath.lineLeft(r + i / 10.0, r);
      down &= x <= prev + 1e-12;
      maxStep = Math.max(maxStep, prev - x);
      prev = x;
    }
    ok(down, "never growing back");
    double half = StaticLineMath.lineLeft(r + T / 2.0, r);
    ok(Math.abs(half - 0.5) < 1e-9 && StaticLineMath.lineLeft(r + T / 8.0, r) > 0.9, "eased: half at half time, slow to start");
    ok(maxStep < 0.06, String.format("no jump between frames (largest step %.4f of the line a tenth of a tick)", maxStep));
  }
}
'''


def harness(S):
    jc, jv = shutil.which("javac"), shutil.which("java")
    if not jc or not jv:
        raise SystemExit("javac / java not found")
    with tempfile.TemporaryDirectory(prefix="reel-") as tmp:
        t = Path(tmp)
        pk = t / "src/com/yourname/radaraddon/parachute"
        pk.mkdir(parents=True)
        (pk / "StaticLineMath.java").write_text(S[MATH], encoding="utf-8")
        (t / "src/ReelHarness.java").write_text(HARNESS, encoding="utf-8")
        c = subprocess.run([jc, "-d", str(t / "out"), *map(str, (t / "src").rglob("*.java"))], capture_output=True, text=True)
        if c.returncode:
            return {"1 StaticLineMath compiles alone": False}
        r = subprocess.run([jv, "-cp", str(t / "out"), "ReelHarness"], capture_output=True, text=True, timeout=60)
        out = {"1 harness ran": r.returncode == 0}
        for line in r.stdout.splitlines():
            if line.startswith(("ok ", "FAIL ")):
                out["1 " + line[5:].split(" (")[0].strip()] = line.startswith("ok")
        return out


def glue(S):
    be, tr, rd = code(S[BE]), code(S[TRAIL]), code(S[R])
    st, sr = body(be, "public static void serverTick("), body(be, "private boolean startReeling(")
    ut, ht = body(be, "public CompoundTag getUpdateTag() {"), body(be, "public void handleUpdateTag(CompoundTag n) {")
    tl = body(rd, "private static void trail(")
    return {
        "2 the line keeps its jumper (hookToTrail's id); the old 4-argument constructor kept": (
            "trails.add(new StaticLineTrail(now, snap, sill, cover, id));" in be and "this(start, snap, sill, cover, null);" in tr
            and "public long reelFrom = Long.MIN_VALUE;" in tr),
        "2 the server: the TRAIL_TICKS limit kept, a reeled line gone REEL_TICKS later, the reel started every tick": (
            "now - t.start > StaticLineMath.TRAIL_TICKS" in st
            and "t.reelFrom != Long.MIN_VALUE && now - t.reelFrom >= StaticLineMath.REEL_TICKS" in st
            and "changed |= be.startReeling(level, now);" in st and st.index("isLiveMinecraftLevel") < st.index("startReeling")),
        "2 started when his entity rides a ParachuteEntity (server only), once": (
            "if (t.reelFrom != Long.MIN_VALUE) {\n\t\t\t\tcontinue;" in sr
            and "level instanceof net.minecraft.server.level.ServerLevel sl ? sl.getEntity(t.who) : null;" in sr
            and "boolean under = e != null && e.getVehicle() instanceof ParachuteEntity;" in sr
            and "if (StaticLineMath.reelNow(t.start, now, under)) {\n\t\t\t\tt.reelFrom = now;" in sr),
        "2 the reel's start synced both ways": (
            'if (tr.reelFrom != Long.MIN_VALUE) {\n\t\t\t\tt.putLong("R", tr.reelFrom);' in ut
            and 'if (t.contains("R")) {\n\t\t\t\ttr.reelFrom = t.getLong("R");' in ht),
        "2 the renderer draws only what is left, nothing when none, the cover at its end": (
            "double keep = StaticLineMath.lineLeft(time, t.reelFrom) * total;" in tl and "if (keep <= 1.0E-3) {\n\t\t\treturn;" in tl
            and tl.index("double keep") < tl.index("ribbon(") and tl.index("ribbon(") < tl.index("if (t.cover) {")),
        "2 nothing saved, nothing marked dirty": "saveAdditional" not in be and "setChanged()" not in be,
    }


MUTANTS = [
    ("never reels by itself", MATH, "return underCanopy || now - start >= REEL_AFTER;", "return false;"),
    ("reels at the jump", MATH, "return underCanopy || now - start >= REEL_AFTER;", "return true;"),
    ("snaps away instead of sliding", MATH, "return 1.0 - q * q * (3.0 - 2.0 * q);", "return q > 0.0 ? 0.0 : 1.0;"),
    ("the jumper forgotten", BE, "trails.add(new StaticLineTrail(now, snap, sill, cover, id));", "trails.add(new StaticLineTrail(now, snap, sill, cover));"),
    ("a reeled line never dropped", BE, "\n\t\t\t\t|| t.reelFrom != Long.MIN_VALUE && now - t.reelFrom >= StaticLineMath.REEL_TICKS);", ");"),
    ("the reel's start not synced", BE, '\t\t\tif (tr.reelFrom != Long.MIN_VALUE) {\n\t\t\t\tt.putLong("R", tr.reelFrom);\n\t\t\t}\n', ""),
    ("drawn whole while reeling", R, "double keep = StaticLineMath.lineLeft(time, t.reelFrom) * total;", "double keep = total;"),
]


def checks(S):
    res = harness(S)
    res.update(glue(S))
    return res


def main():
    S = {rel: (J / rel).read_text(encoding="utf-8") for rel in (MATH, TRAIL, BE, R)}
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
    for t, args in (("test_t5_static_line.py", []), ("test_static_line_freefall.py", []), ("test_pc7_npc_parachute.py", ["--quick"]),
                    ("test_pc6_dive_exit.py", [])):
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
