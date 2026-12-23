"""PERF2 terrain memo + TAOV spawn pacing (card docs/ai/tasks/2026-10-30-perf2-terrain-taov-spawn.md).

Compiles the pure classes (ShipDepthBook/Region/Tally/Gen, CampaignHeightMemo, CampaignSpawnPace) with ai/ship/nav/**, ShipHelmModel and
TacV plus tools/ai/perf2/Perf2Harness.java (javac --release 17, no Minecraft types) and checks:
  terrain   the SH-NAV chart's call pattern (4 patrolling ships + 6 virtual aircraft) over a faithful copy of the old memos and over the
            new ones: every known answer is the generator's, aircraft probe/defer counts unchanged, server-thread ship probes cut
  identity  with no eviction anywhere the chart's answer stream is bit-identical old / new (worker with random latency) / new without worker
  unit      per-tick allowance, worker self check, LRU keeps the region in use, memo generations keep recent keys
  pace      old vs paced spawn loop on one reinforcement wave: same hulls in the same order, at most one heavy spawn a tick, less lag
  sources   wiring in CampaignBodies / CampaignBudget / CampaignTerrain / ShipDepth / ShipDepthWorker
  mutations each key gate removed in turn must make its check fail
Usage: python tools/ai/test_perf2_terrain_spawn.py [--ticks N] [--no-mutations]
"""
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
HARNESS = ROOT / "tools/ai/perf2/Perf2Harness.java"
PEEK = ROOT / "tools/ai/perf2/CampaignPeek.java"
PASS = FAIL = 0

PURE = ["ai/ship/ShipDepthBook.java", "ai/ship/ShipDepthRegion.java", "ai/ship/ShipDepthTally.java", "ai/ship/ShipDepthGen.java",
        "campaign/CampaignHeightMemo.java", "campaign/CampaignSpawnPace.java"]


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)
    return ok


def rd(rel):
    return (SRC / rel).read_text(encoding="utf-8")


def code(text):
    """Source without comments (doc arrows are not lambdas)."""
    return re.sub(r"//[^\n]*", "", re.sub(r"/\*.*?\*/", "", text, flags=re.S))


def tools():
    home = os.environ.get("JAVA_HOME")
    for cand in ([Path(home) / "bin"] if home else []) + [Path(p).parent for p in filter(None, [shutil.which("javac")])]:
        for exe in ("javac", "javac.exe"):
            if (cand / exe).exists():
                return cand / exe, cand / exe.replace("javac", "java")
    return None, None


def build(jc, tmp, edits=None):
    """Copies the sources (with optional {rel: [(old, new)]} edits) and compiles; returns the class dir or None."""
    src = tmp / "src"
    if src.exists():
        shutil.rmtree(src)
    files = []
    rels = sorted(str(p.relative_to(SRC)) for p in (SRC / "ai/ship/nav").glob("*.java")) + ["ai/ship/ShipHelmModel.java", "ai/tac/TacV.java"] + PURE
    for rel in rels:
        text = rd(rel)
        for old, new in (edits or {}).get(rel, []):
            if old not in text:
                raise SystemExit("mutation anchor missing in %s: %s" % (rel, old))
            text = text.replace(old, new)
        dst = src / "com/yourname/radaraddon" / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        dst.write_text(text, encoding="utf-8")
        files.append(str(dst))
    peek = src / "com/yourname/radaraddon/campaign/CampaignPeek.java"
    shutil.copy(PEEK, peek)
    shutil.copy(HARNESS, src / "Perf2Harness.java")
    files += [str(peek), str(src / "Perf2Harness.java")]
    out = tmp / "out"
    if out.exists():
        shutil.rmtree(out)
    r = subprocess.run([str(jc), "--release", "17", "-encoding", "UTF-8", "-proc:none", "-Xlint:-options", "-nowarn", "-d", str(out)] + files,
                       capture_output=True, text=True)
    if r.returncode:
        print(r.stdout + r.stderr)
        return None
    return out


def run(jv, out, *args):
    env = dict(os.environ)
    env.pop("JAVA_TOOL_OPTIONS", None)
    r = subprocess.run([str(jv), "-Xss16m", "-cp", str(out), "Perf2Harness"] + [str(a) for a in args], capture_output=True, text=True, env=env, timeout=900)
    if r.returncode:
        print(r.stdout + r.stderr)
        return None
    return json.loads(r.stdout)


def terrain_checks(t, ide, cor):
    o, n = t["old"], t["new"]
    check(o["wrong"] == 0 and n["wrong"] == 0 and o["answers"] > 100000,
          "terrain: every known chart answer equals the generator at the cell centre (old %d / new %d answers)" % (o["answers"], n["answers"]))
    check(n["shipGenMax"] <= 24 and n["stats"]["probes"] <= 24 * n["ticks"] and n["stats"]["deferred"] > 0,
          "terrain: new allowance holds (max %d ship probes a tick <= 24, %d deferred to later ticks)" % (n["shipGenMax"], n["stats"]["deferred"]))
    check(n["shipGenSum"] * 3 <= o["shipGenSum"],
          "terrain: server-thread generator probes of the ship chart cut to <= 1/3: %d -> %d (avg %.2f -> %.2f a tick, worker %d)"
          % (o["shipGenSum"], n["shipGenSum"], o["shipGenAvg"], n["shipGenAvg"], n["stats"]["worker"]))
    check(o["airProbes"] == n["airProbes"] and o["airDeferred"] == n["airDeferred"] and o["airGenSum"] == n["airGenSum"],
          "terrain: aircraft probes / deferrals unchanged (%d / %d): ship probes still charge the shared per-tick count" % (n["airProbes"], n["airDeferred"]))
    check(not o["grounded"] and not n["grounded"], "terrain: no hull over water shallower than its draft (old / new)")
    check(o["stats"]["genHits"] <= o["airProbes"],
          "terrain: old genHeight memo got no hits from the ship chart (hits %d <= aircraft probes %d; ShipDepth already keeps those cells)" % (o["stats"]["genHits"], o["airProbes"]))
    a, b, c = ide["old"], ide["new"], ide["noWorker"]
    check(a["hash"] == b["hash"] == c["hash"] and a["nan"] == b["nan"] == c["nan"] and a["answers"] == b["answers"],
          "identity: with no eviction the chart's %d answers are bit-identical old / new+worker / new without worker (hash %s)" % (a["answers"], a["hash"]))
    check(b["stats"]["worker"] > 0 and b["shipGenSum"] < a["shipGenSum"], "identity: the worker answered %d of %d probes" % (b["stats"]["worker"], b["stats"]["probes"]))
    check(cor["stats"]["mismatch"] == 1 and cor["stats"]["workerOff"] and cor["wrong"] == 0,
          "self check: a worker off by one is caught once, dropped, and no wrong value reaches the chart")


def unit_checks(u, p):
    b = u["budget"]
    check(b["known"] == 24 and b["nan"] == 76 and b["offers"] == 76 and b["charges"] == 48 and b["known2"] == 48,
          "unit: 24 probes a tick, the other 76 NaN and offered to the worker; next tick 24 more become known (from worker answers): %s" % b)
    tc = u["timecap"]
    check(tc["known"] == 1 and tc["known2"] == 1 and tc["offers"] == 198,
          "unit: 11-06 time cap - once a tick's probe time is spent the rest go to the worker, next tick starts fresh: %s" % tc)
    s = u["selfcheck"]
    check(s["wrong"] == 0 and s["mismatch"] == 1 and s["off"], "unit: self check drops a bad worker: %s" % s)
    l = u["lru"]
    check(l["hotReprobed"] == 0 and l["evicted"] > 0 and l["regions"] <= 256, "unit: LRU keeps the region in use through a 4x sweep: %s" % l)
    m = u["memo"]
    check(m["lostRecent"] == 0 and m["wrong"] == 0 and m["hotLost"] == 0 and m["turnovers"] >= 3,
          "unit: memo generations keep the last `limit` keys and a key in use (no whole clear): %s" % m)
    a = p["after"]
    check(a["first"] == 0 and a["hold"] == 28 and a["mateSameTick"] == 2 and a["next20"] == 1 and a["coolUntil"] == 68 and a["atCool"] == 0,
          "pace unit: after a 1400 ms spawn: nothing else that tick, other heavy work holds 28 ticks, next spawn at +48 ticks: %s" % a)
    check(p["starve"]["wentAt"] <= p["starve"]["limit"] + 1, "pace unit: a big hull never waits more than STARVE_TICKS for a fresh tick: %s" % p["starve"])
    check(p["mates"]["sameTick"] == 3, "pace unit: light formation mates still share a tick up to 300 ms: %s" % p["mates"])
    check(p["heavyAfterLight"]["light"] == 0 and p["heavyAfterLight"]["big"] == 2,
          "pace unit: a big hull waits for the next tick after another spawn of this tick: %s" % p["heavyAfterLight"])
    check(p["mateAfterHeavy"] == 2, "pace unit: even a light mate that fits under 300 ms waits after a heavy spawn of its tick (%d)" % p["mateAfterHeavy"])


def pace_checks(r):
    o, n = r["old"], r["new"]
    check(o["spawned"] == n["spawned"] == 15 and o["order"] == n["order"], "pace: same 15 hulls in the same order (%s)" % n["order"])
    check(n["maxHeavyPerTick"] <= 1, "pace: at most one heavy spawn a tick (old %d, new %d)" % (o["maxHeavyPerTick"], n["maxHeavyPerTick"]))
    check(n["maxBehindMs"] < o["maxBehindMs"] and n["maxBehindMs"] <= 1400,
          "pace: worst lag %d -> %d ms (only the single TAOV spawn left; it cannot be split from the scheduler)" % (o["maxBehindMs"], n["maxBehindMs"]))
    check(n["lastSpawn"] - o["lastSpawn"] <= 200, "pace: the wave completes within 10 s of the old schedule (old %d, new %d ticks)" % (o["lastSpawn"], n["lastSpawn"]))


def source_checks():
    bodies, budget, terrain = rd("campaign/CampaignBodies.java"), rd("campaign/CampaignBudget.java"), rd("campaign/CampaignTerrain.java")
    depth, worker, nav = rd("ai/ship/ShipDepth.java"), rd("ai/ship/ShipDepthWorker.java"), rd("ai/ship/ShipNav.java")
    sched = bodies.split("static void schedule(ServerLevel l,CampaignSavedData d,CampaignUnit retry,boolean mate){")[1].split("\n    }\n")[0]
    i_admit, i_take = sched.find("paceGate.admit("), sched.find("if(formation==0&&!CampaignBudget.take())break;")
    check(0 <= i_admit < i_take and "CampaignBudget.fresh()" in sched and "paceGate.spawned(d.clock,u.blueprint,spawnNs)" in sched
          and "CampaignBudget.spike(hold)" in sched, "sources: schedule asks CampaignSpawnPace before the budget and reports the TAOV time")
    check("spawnNs=Math.max(1,System.nanoTime()-t0)" in bodies and "TaovAISpawningUtils.spawnVehicleFromUnit(template,u.pos,l,bb)" in bodies,
          "sources: materialize times TAOV's own spawn call (also when it throws)")
    check("if (holdTicks > 0) {" in budget and "if (heavyDone && !room())" in budget and "static void spike(int ticks)" in budget and "holdTicks == 0 && !heavyDone && !spiked" in budget,
          "sources: CampaignBudget holds heavy work through the catch-up ticks after a big spawn")
    check("GEN_CACHE.clear()" not in terrain and "new CampaignHeightMemo(GEN_CACHE_LIMIT)" in terrain and terrain.count("getGenerator().getBaseHeight") == 1
          and "clearCache(ServerLevel l)" in terrain and "CampaignTerrain.clearCache(l);" in rd("campaign/CampaignRuntime.java"),
          "sources: genHeight memo per world with generations (no whole clear), one generator call site")
    check("book.floorY(x, z, now, TALLY, gen)" in depth and "GEN.clear()" not in depth and "ShipDepth.forget(l);" in nav,
          "sources: ShipDepth goes through ShipDepthBook; a world unload drops its book")
    check("reviewed = ENABLED ? AmmoVanillaHeightCapture.tryCapture(l) : null" in worker
          and re.search(r"if\s*\(reviewed != null\s*&& l.getChunkSource\(\).getGenerator\(\) instanceof NoiseBasedChunkGenerator noise\)", worker)
          and "new NoiseBasedChunkGenerator(c.biomes, c.settings)" in worker.split("public void run()")[1]
          and "terrain.isCurrent(l.getServer(), l.getSeed())" in worker
          and "radaraddon.shipDepthWorker" in worker and "setDaemon(true)" in worker
          and not re.search(r"getChunk|ServerLevel\s+\w+\s*;|\.level\b", worker.split("public void run()")[1]),
          "sources: worker only for reviewed vanilla generators, own generator, never a world/chunk on its thread, -D switch")
    bad = [f for f in PURE if re.search(r"import net\.minecraft|import net\.minecraftforge|org\.valkyrienskies", rd(f))]
    check(not bad, "sources: pure classes have no Minecraft / Forge / VS types " + str(bad))
    lam = [f for f in PURE + ["ai/ship/ShipDepth.java", "ai/ship/ShipDepthWorker.java", "ai/ship/ShipDepthLevelGen.java", "ai/ship/ShipDepthCapture.java",
                              "ai/ship/ShipDepthJob.java"] if re.search(r"->|::|new [A-Z]\w*(<[^>]*>)?\(\)\s*\{", code(rd(f)))]
    check(not lam, "sources: no lambdas / method refs / anonymous classes on the tick path " + str(lam))


MUTATIONS = [
    ("allowance off", {"ai/ship/ShipDepthBook.java": [("if (!tally.take(now)) {", "if (false && !tally.take(now)) {")]}, "unit", "budget"),
    ("worker answer taken without the allowance", {"ai/ship/ShipDepthBook.java": [
        ("		int px = cx * CELL + CELL / 2, pz = cz * CELL + CELL / 2;\n",
         "		int px = cx * CELL + CELL / 2, pz = cz * CELL + CELL / 2;\n		if (r != null && r.ready != null && !Float.isNaN(r.ready[i])) { r.known[i] = r.ready[i]; return r.known[i]; }\n")]}, "identity", None),
    ("time cap off", {"ai/ship/ShipDepthTally.java": [("if (used >= perTick || spent >= nanosPerTick) return false;", "if (used >= perTick) return false;")]}, "unit", "timecap"),
    ("self check off", {"ai/ship/ShipDepthBook.java": [("if (checks < SELF_CHECK) {", "if (false) {")]}, "corrupt", None),
    ("eviction drops everything", {"ai/ship/ShipDepthBook.java": [("if (dropped >= EVICT || r.used > cut) continue;", "if (false) continue;")]}, "unit", "lru"),
    ("memo cleared whole", {"campaign/CampaignHeightMemo.java": [("if (youngSize >= limit) turnover();", "if (youngSize >= limit) clear();")]}, "unit", "memo"),
    ("no cooldown", {"campaign/CampaignSpawnPace.java": [("coolUntil = Math.max(coolUntil, clock + cooldownTicks(ns));", "")]}, "paceunit", "cool"),
    ("spawns after a heavy one in its tick", {"campaign/CampaignSpawnPace.java": [("if (heavyThisTick) {", "if (false) {")]}, "paceunit", "mate"),
    ("heavy after another spawn of the tick", {"campaign/CampaignSpawnPace.java": [("if (spentNs > 0) {", "if (false) {")]}, "paceunit", "heavyAfterLight"),
    ("formation mates uncapped", {"campaign/CampaignSpawnPace.java": [("if (mate && spentNs + want > TICK_SPAWN_NS) {", "if (false) {")]}, "paceunit", "mates"),
    ("no fresh-tick rule", {"campaign/CampaignSpawnPace.java": [("if (!fresh) {", "if (false) {")]}, "paceunit", "starve"),
]


def mutation_fails(jv, out, mode, part, ticks):
    """True when the mutated build fails the check its mode covers."""
    if mode == "unit":
        u = run(jv, out, "unit")
        if u is None:
            return True
        x = u[part]
        if part == "budget":
            return not (x["known"] == 24 and x["nan"] == 76)
        if part == "timecap":
            return not (x["known"] == 1 and x["known2"] == 1)
        if part == "lru":
            return x["hotReprobed"] != 0
        return not (x["lostRecent"] == 0 and x["hotLost"] == 0)
    if mode == "identity":
        r = run(jv, out, "identity", ticks)
        return r is None or not (r["old"]["hash"] == r["new"]["hash"] == r["noWorker"]["hash"])
    if mode == "corrupt":
        r = run(jv, out, "corrupt", ticks)
        return r is None or r["wrong"] > 0
    if mode == "paceunit":
        r = run(jv, out, "paceunit")
        if r is None:
            return True
        if part == "mate":
            return r["mateAfterHeavy"] != 2
        if part == "heavyAfterLight":
            return r["heavyAfterLight"]["big"] != 2
        if part == "mates":
            return r["mates"]["sameTick"] != 3
        if part == "starve":
            return r["starve"]["waited"] != r["starve"]["limit"]
        return r["after"]["next20"] != 1
    if mode == "pace":
        r = run(jv, out, "pace")
        return r is None or r["new"]["maxHeavyPerTick"] > 1
    return False


def main():
    ticks = 8000
    if "--ticks" in sys.argv:
        ticks = int(sys.argv[sys.argv.index("--ticks") + 1])
    jc, jv = tools()
    if jc is None:
        check(False, "javac found")
        return 1
    tmp = Path(tempfile.mkdtemp(prefix="perf2ts_"))
    try:
        out = build(jc, tmp)
        if not check(out is not None, "pure classes + nav + harness compile (javac --release 17)"):
            return 1
        t, ide, cor = run(jv, out, "terrain", ticks), run(jv, out, "identity", ticks), run(jv, out, "corrupt", ticks)
        u, pu, pc = run(jv, out, "unit"), run(jv, out, "paceunit"), run(jv, out, "pace")
        if not check(None not in (t, ide, cor, u, pu, pc), "harness runs"):
            return 1
        o, n = t["old"], t["new"]
        print("  .. terrain %d ticks: ship generator probes on the server thread old %d (avg %.2f, p95 %d, max %d) -> new %d (avg %.2f, p95 %d, max %d); "
              "worker %d; chart hits %d; NaN answers %d / %d; old clears %d" % (ticks, o["shipGenSum"], o["shipGenAvg"], o["shipGenP95"], o["shipGenMax"],
                                                                                n["shipGenSum"], n["shipGenAvg"], n["shipGenP95"], n["shipGenMax"], n["stats"]["worker"],
                                                                                n["stats"]["hits"], o["nan"], n["nan"], o["clears"]))
        print("  .. pace old %s" % json.dumps(pc["old"]))
        print("  .. pace new %s" % json.dumps(pc["new"]))
        terrain_checks(t, ide, cor)
        unit_checks(u, pu)
        pace_checks(pc)
        source_checks()
        if "--no-mutations" not in sys.argv:
            for name, edits, mode, part in MUTATIONS:
                mout = build(jc, tmp / "m", edits)
                check(mout is not None and mutation_fails(jv, mout, mode, part, min(ticks, 4000)), "mutation '%s' is caught (%s)" % (name, mode))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    print("test_perf2_terrain_spawn: pass=%d fail=%d" % (PASS, FAIL))
    return 0 if FAIL == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
