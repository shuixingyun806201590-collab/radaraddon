#!/usr/bin/env python3
"""AH-1 AI aircraft take no HP (user 11-03 "不管什么 AI 飞机都没扣血"). Offline, no Minecraft / TAOV.

An AI aircraft is several VS ships (fuselage with the TAOV AI manager + ControlCraft flaps / rudders / gear, Clockwork
rotors). MixinAIManagerCombatMass reads AiCombatMass.effectiveMass(getShipOrGroundID()) and reports noteHpSpan under
that same id; hits were booked under the struck ship's id, so a hit on a sub-ship never reached the bar.

  S  real AiCombatMass.canonical + effectiveMass method text (javac, stubbed OwnAirframe / TerminalDiag): a CIWS / SAM
     hit on a flap, a rotor, the fuselage; a lone ship; a ship with no span report yet. The manager's effective mass
     (what its HP bar is computed from) must drop for every hit on its airframe; untouched for other ships.
  W  applyFraction books to canonical(level, id); CIWS reads the canonical debit; NavalWarhead air kill uses it;
     discardAi targets the manager's ship.
  M  mutants.

Run: python tools/ai/test_ai_aircraft_hp.py            (must PASS)
     python tools/ai/test_ai_aircraft_hp.py --rev REV  (pre-AH-1 tree: must FAIL)
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = "src/main/java/com/yourname/radaraddon/"
FILES = {"acm": "munitions/AiCombatMass.java", "naval": "fleet/NavalWarhead.java"}


def read(rev, rel):
    if rev is None:
        f = ROOT / J / rel
        return f.read_text(encoding="utf-8") if f.exists() else ""
    r = subprocess.run(["git", "show", f"{rev}:{J}{rel}"], cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
    return r.stdout if r.returncode == 0 else ""


def method(src, sig):
    i = src.find(sig)
    if i < 0:
        return ""
    j = src.index("{", i)
    d = 0
    for k in range(j, len(src)):
        d += src[k] == "{"
        d -= src[k] == "}"
        if d == 0:
            return src[i:k + 1]
    return ""


def sim(src):
    acm = src["acm"]
    canon = method(acm, "public static long canonical(@Nullable ServerLevel level, long shipId)")
    eff = method(acm, "public static double effectiveMass(long shipId, double vsMass)")
    apply = method(acm, "static double applyFraction(long shipId, double vsMass, double fraction,\n\t\t\t@Nullable ServerLevel level")
    books_canonical = "if (level != null) shipId = canonical(level, shipId);" in apply
    if not eff:
        return [(False, "S effectiveMass present")]
    if not canon:   # pre-AH-1: no mapping at all
        canon = "public static long canonical(ServerLevel level, long shipId) { return shipId; }"
    canon = canon.replace("@Nullable ", "").replace("com.yourname.radaraddon.radar.OwnAirframe.members", "Graph.members") \
        .replace("com.yourname.radaraddon.destruction.TerminalDiag.note", "Graph.note")
    harness = """import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
class ServerLevel {}
record AiCombatDebit(double baseline, double debit) {}
class Graph {
  static Map<Long, long[]> G = new HashMap<>();
  static long[] members(ServerLevel l, long id) { return G.getOrDefault(id, new long[]{id}); }
  static void note(String k, String t) {}
}
public class H {
  static final ConcurrentHashMap<Long, AiCombatDebit> BY_SHIP = new ConcurrentHashMap<>();
  static final ConcurrentHashMap<Long, Double> HP_SPAN = new ConcurrentHashMap<>();
  %s
  %s
  // applyFraction's booking: the id it books under (canonical when the production code maps it), span units
  static void hit(ServerLevel l, long id, double fraction) {
    long book = %s ? canonical(l, id) : id;
    Double span = HP_SPAN.get(book);
    double unit = span != null ? span : 1000.0;
    BY_SHIP.merge(book, new AiCombatDebit(1000.0, unit * fraction), (a, b) -> new AiCombatDebit(a.baseline(), a.debit() + b.debit()));
  }
  public static void main(String[] a) {
    ServerLevel l = new ServerLevel();
    long FUSE = 100, FLAP = 101, ROTOR = 102, LONE = 200, NEW = 300, NEWSUB = 301;
    long[] plane = {FUSE, FLAP, ROTOR};
    Graph.G.put(FUSE, plane); Graph.G.put(FLAP, plane); Graph.G.put(ROTOR, plane);
    Graph.G.put(NEW, new long[]{NEW, NEWSUB}); Graph.G.put(NEWSUB, new long[]{NEWSUB, NEW});
    HP_SPAN.put(FUSE, 800.0); HP_SPAN.put(LONE, 500.0);      // managers report their span under their own ship id
    double m0 = effectiveMass(FUSE, 1000);
    hit(l, FLAP, 0.012);  double m1 = effectiveMass(FUSE, 1000);
    hit(l, ROTOR, 0.012); double m2 = effectiveMass(FUSE, 1000);
    hit(l, FUSE, 0.012);  double m3 = effectiveMass(FUSE, 1000);
    double lone0 = effectiveMass(LONE, 600); hit(l, LONE, 0.1); double lone1 = effectiveMass(LONE, 600);
    hit(l, NEWSUB, 0.1);   // no span reported yet anywhere in that group: booked as before
    System.out.println("m0=" + m0 + " m1=" + m1 + " m2=" + m2 + " m3=" + m3 + " lone0=" + lone0 + " lone1=" + lone1
        + " flapBooked=" + BY_SHIP.containsKey(FLAP) + " newsubBooked=" + BY_SHIP.containsKey(NEWSUB) + " newBooked=" + BY_SHIP.containsKey(NEW));
  }
}
""" % (canon, eff, "true" if books_canonical else "false")
    with tempfile.TemporaryDirectory() as td:
        f = Path(td) / "H.java"
        f.write_text(harness, encoding="utf-8")
        r = subprocess.run(["javac", "-nowarn", "-d", td, str(f)], capture_output=True, text=True)
        if r.returncode != 0:
            return [(False, "S compiles: " + r.stderr[-600:])]
        out = subprocess.run(["java", "-cp", td, "H"], capture_output=True, text=True).stdout.strip()
    kv = dict(x.split("=") for x in out.split())
    f = {k: float(v) for k, v in kv.items() if v not in ("true", "false")}
    return [
        (f["m1"] < f["m0"] - 9.0, f"S flap hit lowers the manager's mass: {f['m0']} -> {f['m1']} (1.2 % of span 800 = 9.6)"),
        (f["m2"] < f["m1"] - 9.0, f"S rotor hit lowers it: {f['m1']} -> {f['m2']}"),
        (f["m3"] < f["m2"] - 9.0, f"S fuselage hit lowers it (as before): {f['m2']} -> {f['m3']}"),
        (kv["flapBooked"] == "false", "S nothing is left on the flap's own (unread) account"),
        (f["lone1"] < f["lone0"], "S a single-ship AI unchanged"),
        (kv["newsubBooked"] == "true" and kv["newBooked"] == "false", "S no span report yet: booked as before (no guess)"),
    ]


def wiring(src):
    acm, nav = src["acm"], src["naval"]
    ciws = method(acm, "public static double onCiwsHitApplied(ServerLevel sl, long shipId, boolean aircraft)")
    disc = method(acm, "public static boolean discardAi(@Nullable ServerLevel level, long shipId)")
    return [
        ("if (level != null) shipId = canonical(level, shipId);" in acm, "W applyFraction books to the manager's ship"),
        ("BY_SHIP.get(canonical(sl, shipId))" in ciws, "W CIWS reads the debit where it was booked"),
        ("shipId = canonical(level, shipId);" in disc, "W discardAi discards the manager's ship"),
        ("long aiId = air.id == 0L ? 0L : AiCombatMass.canonical(level, air.id);" in nav
         and "AiCombatMass.sinkNow(level, aiId, vs);" in nav, "W SAM air kill on a sub-ship goes to the manager's ship"),
        ('"ai_sub_ship"' in acm, "W a remapped hit is logged (throttled)"),
    ]


MUTANTS = [
    ("no remap in applyFraction", "acm", "if (level != null) shipId = canonical(level, shipId);", ""),
    ("canonical ignores the group", "acm", "if (id != shipId && HP_SPAN.containsKey(id)) {", "if (false) {"),
    ("canonical guesses without a span", "acm", "return shipId;\n\t}\n\n\tpublic static double effectiveMass",
     "return group.length > 1 ? group[group.length - 1] : shipId;\n\t}\n\n\tpublic static double effectiveMass"),
]


def run(src, quiet=False):
    res = sim(src) + wiring(src)
    if not quiet:
        for ok, n in res:
            print(("PASS " if ok else "FAIL ") + n)
    return [n for ok, n in res if not ok]


def main():
    rev = sys.argv[sys.argv.index("--rev") + 1] if "--rev" in sys.argv else None
    src = {k: read(rev, v) for k, v in FILES.items()}
    failed = run(src)
    rc = 0 if not failed else 1
    if rev is None and not failed:
        for name, k, a, b in MUTANTS:
            if a not in src[k]:
                print("FAIL mutant anchor missing: " + name); rc = 1; continue
            m = dict(src); m[k] = src[k].replace(a, b, 1)
            caught = run(m, quiet=True)
            print(("PASS mutant caught: " if caught else "FAIL mutant survived: ") + name)
            rc |= 0 if caught else 1
    print(f"test_ai_aircraft_hp: {'PASS' if rc == 0 else 'FAIL'} ({len(failed)} failed); compile/live NOT_RUN")
    return rc


if __name__ == "__main__":
    sys.exit(main())
