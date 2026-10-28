"""CZ-3 (user 10-28 "看看我们的控制区 ai 有没有优化问题…还有相关区块问题", spark w3zWH1LOrx): chunk-ticket census and exact
reflection caches.

1. ChunkTicketCoverage (real class, compiled with fastutil): for random ticket worlds (clustered players, a moving ticket trail,
   radius-1 terrain tickets, far forced tickets, levels 22..44) the holders / full chunks each group covers, and keeps alone,
   equal the definition (level = min over tickets of ticket level + Chebyshev distance; holder <= 44, full <= 33) brute-forced
   in Python. Mutant: a 4-neighbour propagation (wrong metric) is caught.
2. ChunkCensusSnapshot.describe / ratesLine (real classes): the summary line reports the model union and the top exclusive
   group; the table has every group; rates are per second / per minute.
3. VS2ReflectionHelper.getShipyardLevel / getShipSlug: the new bodies (cut from the source) and the old ones (cut from git HEAD~
   or the copy below) compiled against the real ReflectCache answer the same for every ship shape (method present / missing /
   throwing / wrong type, m_getShipyard set or not); the new ones never call Class.getMethod per call.
4. Source contracts: census mixins only observe (no cancel / setReturnValue), SRG names match the 1.20.1 mapping, both mixins
   are listed, the census never adds or removes a ticket, the off switch, the cached-on-success-only reflection in
   ServerEvents and MixinCannonControllerTelDrive.
Needs a JDK and fastutil from the Gradle cache (or MC_LIBS); else the runtime parts SKIP.
Run: python tools/ai/test_chunk_census.py
"""
from pathlib import Path
import json
import os
import random
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = SKIP = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def find_jar(pattern):
    roots = [Path(os.environ["MC_LIBS"])] if os.environ.get("MC_LIBS") else []
    roots.append(Path.home() / ".gradle/caches/modules-2/files-2.1")
    for r in roots:
        if r.is_dir():
            hits = sorted(r.rglob(pattern))
            if hits:
                return hits[-1]
    return None


# ---------------------------------------------------------------- 1. coverage vs the definition
MAX, FULL = 44, 33


def brute(groups, limit):
    """groups: list of [(x, z, level)]; returns (union, covered[], exclusive[])."""
    cover = []
    for tickets in groups:
        s = set()
        for x, z, lv in tickets:
            r = limit - lv
            if r < 0:
                continue
            for dx in range(-r, r + 1):
                for dz in range(-r, r + 1):
                    s.add((x + dx, z + dz))
        cover.append(s)
    count = {}
    for g, s in enumerate(cover):
        for p in s:
            count[p] = count.get(p, 0) + 1
    excl = [sum(1 for p in s if count[p] == 1) for s in cover]
    return len(count), [len(s) for s in cover], excl


def world(seed):
    rnd = random.Random(seed)
    groups = []
    # real players: view distance square of level-31 tickets
    g = []
    for _ in range(rnd.randint(1, 3)):
        cx, cz = rnd.randint(-40, 40), rnd.randint(-40, 40)
        for dx in range(-4, 5):
            for dz in range(-4, 5):
                g.append((cx + dx, cz + dz, 31))
    groups.append(g)
    # fake players far away
    g = []
    for _ in range(rnd.randint(0, 3)):
        cx, cz = rnd.randint(-200, 200), rnd.randint(-200, 200)
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                g.append((cx + dx, cz + dz, 31))
    groups.append(g)
    # follow tickets along a flight path (radius 3 -> level 30), lead tickets, terrain radius-1 (level 32)
    g, t = [], []
    x, z = rnd.randint(-60, 60), rnd.randint(-60, 60)
    for _ in range(rnd.randint(1, 6)):
        x += rnd.randint(-3, 3)
        z += rnd.randint(-3, 3)
        g.append((x, z, 30))
        for dx in range(-1, 2):
            for dz in range(-1, 2):
                t.append((x + dx, z + dz, 32))
    groups.append(g)
    groups.append(t)
    # a few forced / spawn / odd levels
    groups.append([(rnd.randint(-300, 300), rnd.randint(-300, 300), rnd.choice([22, 33, 40, 44, 45])) for _ in range(rnd.randint(0, 4))])
    groups.append([])  # an empty group
    return groups


COV_PROBE = r"""
package probe;
import com.yourname.radaraddon.world.ChunkTicketCoverage;
import java.io.*; import java.util.*;
public class CovProbe {
  public static void main(String[] a) throws Exception {
    BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
    StringBuilder out = new StringBuilder("[");
    String line; boolean first = true;
    while ((line = in.readLine()) != null && !line.isEmpty()) {
      String[] parts = line.split(";", -1);
      ChunkTicketCoverage c = new ChunkTicketCoverage(parts.length);
      for (int g = 0; g < parts.length; g++) {
        if (parts[g].isEmpty()) continue;
        for (String t : parts[g].split(",")) { String[] v = t.split(":");
          c.add(g, ChunkTicketCoverage.pack(Integer.parseInt(v[0]), Integer.parseInt(v[1])), Integer.parseInt(v[2])); }
      }
      if (!first) out.append(","); first = false;
      out.append("[");
      for (int lim : new int[]{ChunkTicketCoverage.MAX_LEVEL, ChunkTicketCoverage.FULL_LEVEL}) {
        c.compute(lim);
        out.append("[").append(c.union).append(",").append(Arrays.toString(c.covered)).append(",").append(Arrays.toString(c.exclusive)).append("]");
        if (lim == ChunkTicketCoverage.MAX_LEVEL) out.append(",");
      }
      out.append("]");
    }
    System.out.println(out.append("]"));
  }
}
"""

SNAP_PROBE = r"""
package com.yourname.radaraddon.world;
import java.util.*;
public class SnapProbe {
  public static void main(String[] a) {
    ChunkCensusSnapshot s = new ChunkCensusSnapshot("minecraft:overworld");
    s.holders = 1234; s.ticking = 77; s.pendingUnload = 5; s.fullLevel = 300; s.realPlayers = 2; s.otherPlayers = 3; s.otherKinds.put("AiBoundFakePlayer", 3);
    for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) s.add("player(real)", ChunkTicketCoverage.pack(dx, dz), 31);
    for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) s.add("player(other)", ChunkTicketCoverage.pack(500 + dx, dz), 31);
    s.add("radaraddon_ai_air", ChunkTicketCoverage.pack(2, 2), 30);
    List<String> lines = new ArrayList<>(); s.describe(lines, true);
    Map<String, long[]> churn = new HashMap<>(); churn.put("player", new long[]{100, 60, 50, 40, 60 * 841}); churn.put("radaraddon_ai_air", new long[]{10, 0, 0, 0, 0});
    lines.add(ChunkCensusSnapshot.ratesLine(new long[]{3000, 300, 60, 30, 300_000}, churn));
    for (String l : lines) System.out.println(l);
  }
}
"""


def run_java(javac, java, cp, sources, main, stdin=""):
    t = Path(tempfile.mkdtemp(prefix="cz3_"))
    try:
        (t / "out").mkdir()
        files = []
        for rel, text in sources.items():
            p = t / "src" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        r = subprocess.run([javac, "-encoding", "UTF-8", "-proc:none", "-nowarn", "-cp", cp, "-d", str(t / "out")] + files,
                           capture_output=True, text=True)
        if r.returncode != 0:
            return None, r.stdout + r.stderr
        p = subprocess.run([java, "-cp", os.pathsep.join([str(t / "out"), cp]), main], input=stdin, capture_output=True, text=True)
        return p.stdout, p.stderr
    finally:
        shutil.rmtree(t, ignore_errors=True)


def coverage_part(javac, java, fu):
    worlds = [world(s) for s in range(40)]
    stdin = "\n".join(";".join(",".join(f"{x}:{z}:{lv}" for x, z, lv in g) for g in w) for w in worlds) + "\n"
    src = {"com/yourname/radaraddon/world/ChunkTicketCoverage.java": (SRC / "world/ChunkTicketCoverage.java").read_text(encoding="utf-8"),
           "probe/CovProbe.java": COV_PROBE}
    out, err = run_java(javac, java, str(fu), src, "probe.CovProbe", stdin)
    check(out is not None and out.strip().startswith("["), f"coverage probe ran: {err[-600:] if err else ''}")
    if not out:
        return
    got = json.loads(out)
    worst = 0
    for w, (hold, full) in zip(worlds, got):
        for limit, res in ((MAX, hold), (FULL, full)):
            want = brute(w, limit)
            ok = res[0] == want[0] and res[1] == want[1] and res[2] == want[2]
            if not ok:
                worst += 1
                if worst <= 3:
                    print("  mismatch", limit, res, want)
    check(worst == 0, f"coverage equals the Chebyshev definition in all {len(worlds)} worlds x 2 limits ({worst} wrong)")
    # the worlds are not trivial: some groups really overlap, some exclusive counts are 0 while covered > 0
    overlap = sum(1 for w, (hold, _) in zip(worlds, got) if sum(hold[1]) > hold[0])
    check(overlap >= 20, f"groups overlap in most worlds ({overlap}/40)")
    # mutant: 4-neighbour (Manhattan) propagation differs from vanilla's 8-neighbour field
    mut = (SRC / "world/ChunkTicketCoverage.java").read_text(encoding="utf-8").replace("if (dx == 0 && dz == 0) continue;",
                                                                                        "if (dx == 0 && dz == 0 || dx != 0 && dz != 0) continue;")
    check(mut != src["com/yourname/radaraddon/world/ChunkTicketCoverage.java"], "mutant applied")
    out2, _ = run_java(javac, java, str(fu), {**src, "com/yourname/radaraddon/world/ChunkTicketCoverage.java": mut}, "probe.CovProbe", stdin)
    bad = 0
    if out2:
        for w, (hold, _) in zip(worlds, json.loads(out2)):
            if hold[0] != brute(w, MAX)[0]:
                bad += 1
    check(bad > 0, f"mutant (4-neighbour reach) caught in {bad} worlds")


def snapshot_part(javac, java, fu):
    src = {f"com/yourname/radaraddon/world/{n}.java": (SRC / f"world/{n}.java").read_text(encoding="utf-8")
           for n in ("ChunkTicketCoverage", "ChunkCensusSnapshot")}
    src["com/yourname/radaraddon/world/SnapProbe.java"] = SNAP_PROBE
    out, err = run_java(javac, java, str(fu), src, "com.yourname.radaraddon.world.SnapProbe")
    check(out is not None and "holders 1234" in out, f"snapshot probe ran: {err[-600:] if err else ''}")
    if not out:
        return
    lines = out.strip().splitlines()
    head = lines[0]
    real = brute([[(dx, dz, 31) for dx in range(-4, 5) for dz in range(-4, 5)]], MAX)[0]
    other = brute([[(500 + dx, dz, 31) for dx in range(-3, 4) for dz in range(-3, 4)]], MAX)[0]
    check(f"(model {real + other}," in head, f"summary has the model union {real + other}: {head[:160]}")
    check("players real 2, other 3 {AiBoundFakePlayer=3}" in head, "summary counts real / other players and their kinds")
    # the air ticket sits inside the real player's square: the player keeps alone only its square minus the ticket's 29x29 reach
    check(f"only kept by: player(other)={other} player(real)={real - 29 * 29}" in head, "groups ordered by holders they alone keep")
    check(any(l.strip().startswith("radaraddon_ai_air") and " 0/" in l for l in lines), "a ticket inside the player square keeps nothing alone")
    rates = lines[-1]
    check("holder level changes 10/s" in rates and "new holders 1.0/s" in rates, f"rates per second: {rates[:120]}")
    check("player +12/-8 (reach 10k)" in rates and "radaraddon_ai_air" not in rates, "new/removed per minute; refresh-only types left out")


# ---------------------------------------------------------------- 3. reflection caches equal the old bodies
OLD_YARD = """    public static ServerLevel getShipyardLevel(Object ship) {
        if (!isVS2Present() || ship == null) return null;
        try {
            if (m_getShipyard != null) {
                Object r = m_getShipyard.invoke(ship);
                if (r instanceof ServerLevel sl) return sl;
            }
            Method m = ship.getClass().getMethod("getShipyard");
            Object r = m.invoke(ship);
            if (r instanceof ServerLevel sl) return sl;
        } catch (Exception e) {
            try {
                Method m = ship.getClass().getMethod("getShipyardLevel");
                Object r = m.invoke(ship);
                if (r instanceof ServerLevel sl) return sl;
            } catch (Exception ignored) {}
        }
        return null;
    }"""
OLD_SLUG = """    public static String getShipSlug(Object ship) {
        if (!isVS2Present() || ship == null) return "";
        for (String method : new String[]{"getSlug", "getName", "getIdAsString"}) {
            try {
                Object r = ship.getClass().getMethod(method).invoke(ship);
                if (r != null) {
                    String s = r.toString();
                    if (!s.isBlank()) return s;
                }
            } catch (Exception ignored) {}
        }
        long id = getShipId(ship);
        return id > 0 ? Long.toString(id) : "";
    }"""


def cut(text, signature):
    i = text.index(signature)
    i = text.rfind("\n", 0, i) + 1
    depth, j = 0, text.index("{", i)
    while True:
        if text[j] == "{":
            depth += 1
        elif text[j] == "}":
            depth -= 1
            if depth == 0:
                return text[i:j + 1]
        j += 1


REFL_SHIPS = r"""
package com.yourname.radaraddon.vs2;
public class Ships {
  public static class ServerLevel { final String n; public ServerLevel(String n){this.n=n;} public String toString(){return n;} }
  public static class A { public Object getShipyard(){ return new ServerLevel("A.yard"); } public Object getShipyardLevel(){ return new ServerLevel("A.level"); } public String getSlug(){return "a";} }
  public static class B { public Object getShipyard(){ return "not a level"; } public Object getShipyardLevel(){ return new ServerLevel("B.level"); } public String getSlug(){return " ";} public String getName(){return "bee";} }
  public static class C { public Object getShipyardLevel(){ return new ServerLevel("C.level"); } public Object getIdAsString(){return null;} }
  public static class D { public Object getShipyard(){ throw new IllegalStateException(); } public Object getShipyardLevel(){ return new ServerLevel("D.level"); } public String getName(){ throw new RuntimeException(); } public String getIdAsString(){return "dee";} }
  public static class E { }
  public static class F { public Object getShipyardLevel(){ throw new IllegalStateException(); } }
}
"""


def refl_class(name, yard, slug):
    return f"""
package com.yourname.radaraddon.vs2;
import java.lang.reflect.Method;
import com.yourname.radaraddon.vs2.Ships.ServerLevel;
public class {name} {{
  static Method m_getShipyard;
  static boolean isVS2Present() {{ return true; }}
  static long getShipId(Object ship) {{ return ship instanceof Ships.E ? 7 : 0; }}
{yard}
  private static final String[] SLUG_METHODS = {{"getSlug", "getName", "getIdAsString"}};
{slug}
}}
"""


REFL_PROBE = r"""
package com.yourname.radaraddon.vs2;
import java.lang.reflect.Method;
public class ReflProbe {
  public static void main(String[] a) throws Exception {
    Object[] ships = { new Ships.A(), new Ships.B(), new Ships.C(), new Ships.D(), new Ships.E(), new Ships.F() };
    StringBuilder sb = new StringBuilder();
    for (int pass = 0; pass < 2; pass++) {
      Method pre = pass == 0 ? null : Ships.C.class.getMethod("getShipyardLevel");
      OldRefl.m_getShipyard = pre; NewRefl.m_getShipyard = pre;
      for (int round = 0; round < 3; round++) for (Object s : ships) {
        String o, n, os, ns;
        try { o = String.valueOf(OldRefl.getShipyardLevel(s)); } catch (Throwable t) { o = "throws " + t.getClass().getSimpleName(); }
        try { n = String.valueOf(NewRefl.getShipyardLevel(s)); } catch (Throwable t) { n = "throws " + t.getClass().getSimpleName(); }
        os = OldRefl.getShipSlug(s); ns = NewRefl.getShipSlug(s);
        sb.append(s.getClass().getSimpleName()).append(pass).append(' ').append(o).append('|').append(n).append(' ').append(os).append('|').append(ns).append('\n');
      }
    }
    System.out.print(sb);
  }
}
"""


def reflection_part(javac, java, fu):
    helper = (SRC / "vs2/VS2ReflectionHelper.java").read_text(encoding="utf-8")
    new_yard = cut(helper, "public static ServerLevel getShipyardLevel(Object ship)")
    new_slug = cut(helper, "public static String getShipSlug(Object ship)")
    check("getMethod(" not in new_yard and "getMethod(" not in new_slug, "new bodies never call Class.getMethod per call")
    check("ReflectCache.publicMethod" in new_yard and "ReflectCache.publicMethod" in new_slug, "new bodies go through ReflectCache")
    src = {
        "com/yourname/radaraddon/vs2/ReflectCache.java": (SRC / "vs2/ReflectCache.java").read_text(encoding="utf-8"),
        "com/yourname/radaraddon/vs2/Ships.java": REFL_SHIPS,
        "com/yourname/radaraddon/vs2/OldRefl.java": refl_class("OldRefl", OLD_YARD, OLD_SLUG),
        "com/yourname/radaraddon/vs2/NewRefl.java": refl_class("NewRefl", new_yard, new_slug),
        "com/yourname/radaraddon/vs2/ReflProbe.java": REFL_PROBE,
        "javax/annotation/Nullable.java": "package javax.annotation; public @interface Nullable {}",
    }
    out, err = run_java(javac, java, str(fu), src, "com.yourname.radaraddon.vs2.ReflProbe")
    check(out is not None and out.count("\n") == 36, f"reflection probe ran 36 cases: {err[-800:] if err else out}")
    if not out:
        return
    diff = []
    for line in out.strip().splitlines():
        name, yard, slug = line.split(" ", 2)
        o, n = yard.split("|")
        os_, ns = slug.split("|")
        if o != n or os_ != ns:
            diff.append(line)
    check(not diff, f"old and new answer the same for every ship shape: {diff[:3]}")
    kinds = {l.split(" ")[1].split("|")[0] for l in out.strip().splitlines()}
    check({"A.yard", "C.level", "D.level", "null"} <= kinds, f"cases cover found / fallback / none: {sorted(kinds)}")


# ---------------------------------------------------------------- 4. source contracts
def contracts():
    dmc = (SRC / "mixin/perf/MixinDistanceManagerCensus.java").read_text(encoding="utf-8")
    cmc = (SRC / "mixin/perf/MixinChunkMapCensus.java").read_text(encoding="utf-8")
    census = (SRC / "world/ChunkTicketCensus.java").read_text(encoding="utf-8")
    snap = (SRC / "world/ChunkCensusSnapshot.java").read_text(encoding="utf-8")
    mixins = json.loads((ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8"))
    listed = mixins.get("mixins", []) + mixins.get("server", []) + mixins.get("client", [])
    check("perf.MixinDistanceManagerCensus" in mixins.get("mixins", []) and "perf.MixinChunkMapCensus" in mixins.get("mixins", []),
          "both census mixins listed (common)")
    for name, text in (("DistanceManager", dmc), ("ChunkMap", cmc)):
        check(".cancel()" not in text and "setReturnValue" not in text and "cancellable = true" not in text, f"{name} census mixin only observes")
        check("require = 0" in text and "remap = false" in text, f"{name} census mixin is optional (require = 0) like PERF-1")
    check('"m_140784_(JLnet/minecraft/server/level/Ticket;)V"' in dmc and '"m_140818_(JLnet/minecraft/server/level/Ticket;)V"' in dmc,
          "addTicket / removeTicket SRG names (1.20.1: m_140784_ / m_140818_)")
    check('"m_140176_(JILnet/minecraft/server/level/ChunkHolder;I)Lnet/minecraft/server/level/ChunkHolder;"' in cmc,
          "updateChunkScheduling SRG name (m_140176_)")
    for srg, what in (("f_140761_", "DistanceManager.tickets"), ("f_140760_", "DistanceManager.playersPerChunk"),
                      ("f_140145_", "ChunkMap.distanceManager"), ("f_140131_", "ChunkMap.pendingUnloads")):
        check(f'"{srg}"' in census, f"census reads {what} by SRG {srg}")
    check("ObfuscationReflectionHelper.findField" in census, "fields through Forge's SRG-aware lookup (dev and production)")
    for bad in ("addRegionTicket", "removeRegionTicket", ".addTicket(", ".removeTicket(", ".getChunk(", "setChunkForced", "getChunkNow"):
        check(bad not in census and bad not in snap, f"census never calls {bad}")
    check('System.getProperty("radaraddon.chunkCensus")' in census, "off switch -Dradaraddon.chunkCensus=false")
    check("setDaemon(true)" in census and "MIN_PRIORITY" in census and "w.execute(" in census, "coverage arithmetic on a daemon census thread")
    check("REPORT_TICKS = 6000" in census, "one summary every 5 minutes")
    check("class " not in snap.split("public final class ChunkCensusSnapshot", 1)[1] and "record " not in census,
          "no inner classes / records (tick path)")
    check("hasPermission(2)" in census and '"radar_chunks"' in census, "/radar_chunks for operators")

    se = (SRC / "ServerEvents.java").read_text(encoding="utf-8")
    m = re.search(r"java\.lang\.reflect\.Method fn = helmTickStart;\s*if \(fn == null\) \{.*?helmTickStart = fn = .*?\}\s*fn\.invoke", se, re.S)
    check(m is not None, "ServerEvents keeps the helm Method once found (a failed lookup retries)")
    check(re.search(r"empCrippleHelms = fn = ", se) is not None, "ServerEvents keeps the EMP Method once found")
    tel = (SRC / "mixin/taov/MixinCannonControllerTelDrive.java").read_text(encoding="utf-8")
    check("@Unique\n\tprivate static volatile Method radar$scopeFn;" in tel and "@Unique\n\tprivate static volatile Method radar$secondaryFn;" in tel,
          "TAOV controller bridge methods cached in @Unique statics")
    check(tel.count("radar$scopeFn = fn;") == 1 and tel.count("radar$secondaryFn = fn;") == 1, "stored only after a successful lookup")
    check("import com.yourname.radaraddon" not in tel, "TAOV mixin still reaches radaraddon only by reflection")


def main():
    global SKIP
    contracts()
    javac, java = shutil.which("javac"), shutil.which("java")
    fu = find_jar("fastutil-8.5*.jar")
    if not javac or not java or not fu:
        SKIP += 1
        print(f"SKIP runtime: javac={bool(javac)} fastutil={fu}")
    else:
        coverage_part(javac, java, fu)
        snapshot_part(javac, java, fu)
        reflection_part(javac, java, fu)
    print(f"PASS {PASS} FAIL {FAIL} SKIP {SKIP}")
    raise SystemExit(1 if FAIL else 0)


if __name__ == "__main__":
    main()
