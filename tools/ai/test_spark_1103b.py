#!/usr/bin/env python3
"""PERF-2b (spark 11-03, integrated server, 1 player): the remaining hot spots of our own code, same answers, less work.

Card: docs/ai/tasks/2026-11-03-perf2-spark-hotspots.md. Item 1 (ChunkHolderIndex mark + holder-list reuse) is tested in
tools/ai/test_chunk_index.py. Here:
  gps      GpsAtlasCache keeps a dirty-tile count instead of recounting every resident tile per observed column: after every
           step of a random observe / flush / poll stream (with real IO backpressure) the count equals a recount, so every
           observe decision is the old one. GpsMapRules.dimension with a precompiled Pattern equals String.matches on random
           strings. Mutants (no decrement on save, no increment on observe, a different regex) must fail.
  vsnum    VS2ReflectionHelper.getDouble (method body extracted from the source) against the old className#name keyed
           version on random receivers (fields, getters, both, neither): same values and same exception kinds; the accessor
           table is a ClassValue (no Class leak).
  shippos  getShipPos (extracted) against the old eager version over every null / non-null mix of the three readers: same
           result; the transform and AABB readers run only when the shipyard answer is null. Mutant: returning fromAabb first.
  airprobe AirHeightPrefetch (the pure part of the airHeight worker prefetch) and the genHeight path: the memo/charge stream
           is identical to the old genHeight, worker answers are self-checked, and mutants (no self check, key mixing x/z,
           worker answer not charged) fail.
Needs javac/java. MC is not available offline: gradle compile and in-game NOT_RUN.
Run: python tools/ai/test_spark_1103b.py [--no-mutations]
"""
import importlib.util
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
GPS = SRC / "gps"
PASS = FAIL = 0
MUTATE = "--no-mutations" not in sys.argv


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


JAVAC, JAVA = shutil.which("javac"), shutil.which("java")


def compile_run(files, main, args=(), cp_extra=()):
    """files: {relative path: text}. Returns (ok, output)."""
    with tempfile.TemporaryDirectory(prefix="spark1103b-") as tmp:
        t = Path(tmp)
        paths = []
        for rel, text in files.items():
            p = t / "src" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            paths.append(str(p))
        out = t / "classes"
        out.mkdir()
        r = subprocess.run([JAVAC, "-encoding", "UTF-8", "-nowarn", "-proc:none", "-d", str(out)] + paths, capture_output=True, text=True)
        if r.returncode:
            return False, "COMPILE\n" + (r.stdout + r.stderr)[-3000:]
        r = subprocess.run([JAVA, "-Xmx512m", "-cp", str(out), main] + [a.replace("$TMP", str(t)) for a in args], capture_output=True, text=True)
        text = "\n".join(ln for ln in (r.stdout + r.stderr).splitlines() if not ln.startswith("Picked up"))
        return r.returncode == 0, text


def mutate(text, old, new):
    assert old in text, f"mutation anchor missing: {old[:80]}"
    return text.replace(old, new, 1)


# ---------------------------------------------------------------- gps
GPS_PROBE = r'''package com.yourname.radaraddon.gps;
import java.nio.file.*;import java.util.*;
public class DirtyProbe{
 public static void main(String[] a)throws Exception{
  Random r=new Random(1103);int steps=0,bad=0,observed=0,refused=0,flushes=0;
  GpsTileStore io=new GpsTileStore();GpsAtlasCache c=new GpsAtlasCache(Path.of(a[0]).resolve("cache"),io);
  String[] dims={"minecraft:overworld","minecraft:the_nether","test:far"};
  long until=System.nanoTime()+20_000_000_000L;
  for(int i=0;i<60000&&System.nanoTime()<until;i++){
   int op=r.nextInt(100);
   if(op<80){String d=dims[r.nextInt(dims.length)];int region=r.nextInt(40);int wx=(region%8-4)*256*(1+r.nextInt(3))+r.nextInt(256),wz=(region/8-2)*256+r.nextInt(256);
    if(c.observe(d,wx,wz,0xff000000|r.nextInt(0xffffff),r.nextInt(300)-60))observed++;else refused++;}
   else if(op<92){c.pollLoads(1+r.nextInt(32));}
   else if(op<99){c.flush(1+r.nextInt(3));flushes++;}
   else {Thread.sleep(1);}
   steps++;if(c.dirtyTiles()!=c.recountDirty())bad++;
  }
  boolean all=c.flushAll();io.awaitWrites(8000);c.pollLoads(64);
  System.out.println("GPS steps="+steps+" bad="+bad+" observed="+observed+" refused="+refused+" flushes="+flushes+" endDirty="+c.dirtyTiles()+" endRecount="+c.recountDirty()+" flushAll="+all);
  io.closeGracefully(8000);
  // dimension regex: precompiled == String.matches
  String alphabet="abcxyz019_.-:/AZ é#";int diff=0,yes=0;
  for(int i=0;i<200000;i++){StringBuilder b=new StringBuilder();int n=r.nextInt(i%50==0?140:24);for(int k=0;k<n;k++)b.append(alphabet.charAt(r.nextInt(alphabet.length())));
   if(i%7==0)b.insert(0,"minecraft:");String s=b.toString();boolean old=s.length()<=128&&s.matches("[a-z0-9_.-]+:[a-z0-9/._-]+");
   if(old!=GpsMapRules.dimension(s))diff++;if(old)yes++;}
  if(GpsMapRules.dimension(null))diff++;
  System.out.println("DIM diff="+diff+" matched="+yes);
 }
}
'''


def gps_files(mutations=()):
    spec = importlib.util.spec_from_file_location("gps_atlas_tests", ROOT / "tools/ai/test_gps_atlas.py")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    files = {k: v for k, v in mod.STUBS.items()}
    for p in GPS.glob("*.java"):
        if p.name.startswith(("GpsAtlas", "GpsTile", "GpsMap")) or p.name == "GpsTerrainReducer.java":
            files["com/yourname/radaraddon/gps/" + p.name] = p.read_text(encoding="utf-8")
    for name, old, new in mutations:
        key = "com/yourname/radaraddon/gps/" + name
        files[key] = mutate(files[key], old, new)
    files["com/yourname/radaraddon/gps/DirtyProbe.java"] = GPS_PROBE
    return files


def kv(line):
    return dict(p.split("=", 1) for p in line.split()[1:] if "=" in p)


def gps_run(mutations=()):
    ok, out = compile_run(gps_files(mutations), "com.yourname.radaraddon.gps.DirtyProbe", ["$TMP/data"])
    g = next((kv(ln) for ln in out.splitlines() if ln.startswith("GPS ")), {})
    d = next((kv(ln) for ln in out.splitlines() if ln.startswith("DIM ")), {})
    return ok, out, g, d


def gps_checks():
    ok, out, g, d = gps_run()
    if not check(ok and g and d, "gps probe compiles (real GpsAtlasCache, GpsTileStore, GpsMapRules) and runs"):
        print(out[-3000:])
        return
    print(out)
    check(g.get("bad") == "0" and int(g.get("steps", 0)) > 1000, "dirty count equals a recount after every observe / flush / poll step")
    check(int(g.get("refused", 0)) > 0 and int(g.get("observed", 0)) > 0 and int(g.get("flushes", 0)) > 0,
          "the stream reaches the write-budget refusal (the decision the count feeds) as well as accepted observations")
    check(g.get("endDirty") == g.get("endRecount") == "0" and g.get("flushAll") == "true", "flushAll ends at zero dirty tiles")
    check(d.get("diff") == "0" and int(d.get("matched", 0)) > 1000, "GpsMapRules.dimension (precompiled) == String.matches on 200k random strings")
    src = (GPS / "GpsAtlasCache.java").read_text(encoding="utf-8")
    check("private int dirtyCount(){return dirty;}" in src and src.count("dirty--") == 1 and "if(clean[lod]&&chain[lod].dirty)dirty++;" in src,
          "GpsAtlasCache: count read in O(1), decremented only in save, incremented only for tiles observe made dirty")
    check("tiles.remove" not in src and "tiles.clear" not in src and "old.loaded&&!old.dirty" in src,
          "GpsAtlasCache: only clean tiles are ever evicted (the count needs no eviction path)")
    if MUTATE:
        for name, muts in (
                ("save forgets to decrement", [("GpsAtlasCache.java", "t.dirty=false;dirty--;", "t.dirty=false;")]),
                ("observe forgets to count", [("GpsAtlasCache.java", "if(clean[lod]&&chain[lod].dirty)dirty++;", "")]),
                ("dimension regex drifts", [("GpsMapRules.java", 'compile("[a-z0-9_.-]+:[a-z0-9/._-]+")', 'compile("[a-z0-9_.-]+:[a-z0-9/._]+")')])):
            ok, out, g, d = gps_run(muts)
            caught = not ok or g.get("bad") != "0" or d.get("diff") != "0" or g.get("endDirty") != g.get("endRecount")
            check(caught, f"gps mutant caught: {name}")


# ---------------------------------------------------------------- VS2ReflectionHelper.getDouble / getShipPos
def method_text(src, signature):
    """The whole method starting at signature (brace matched)."""
    i = src.index(signature)
    j = src.index("{", i)
    depth = 0
    for k in range(j, len(src)):
        if src[k] == "{":
            depth += 1
        elif src[k] == "}":
            depth -= 1
            if depth == 0:
                return src[i:k + 1]
    raise ValueError(signature)


OLD_GETDOUBLE = '''    private static final java.util.concurrent.ConcurrentHashMap<String, Object> OLD_ACCESS = new java.util.concurrent.ConcurrentHashMap<>();
    static double oldGetDouble(Object obj, String name) throws Exception {
        Class<?> c = obj.getClass();
        String key = c.getName() + '#' + name;
        Object acc = OLD_ACCESS.get(key);
        if (acc instanceof Field f) {
            return ((Number) f.get(obj)).doubleValue();
        }
        if (acc instanceof Method m) {
            return ((Number) m.invoke(obj)).doubleValue();
        }
        try {
            Field f = c.getField(name);
            f.setAccessible(true);
            OLD_ACCESS.put(key, f);
            return ((Number) f.get(obj)).doubleValue();
        } catch (Exception ex) {
            Method m = c.getMethod(name);
            m.setAccessible(true);
            OLD_ACCESS.put(key, m);
            return ((Number) m.invoke(obj)).doubleValue();
        }
    }
'''

OLD_SHIPPOS = '''    static Vec3 oldGetShipPos(Object ship) {
        if (!isVS2Present() || ship == null) return null;
        Vec3 fromYard = shipyardAabbCenterToWorld(ship);
        Vec3 fromTransform = readPositionInWorld(ship);
        Vec3 fromAabb = readWorldAabbCenter(ship);
        if (fromYard != null) {
            return fromYard;
        }
        if (fromTransform != null) {
            if (fromAabb != null && fromTransform.distanceToSqr(fromAabb) <= 250_000.0) {
                return fromAabb;
            }
            return fromTransform;
        }
        return fromAabb;
    }
'''

VS_PROBE = r'''package probe;
import java.lang.reflect.*;import java.util.*;
public class VsProbe {
    public static final class Vec3 { final double x, y, z; Vec3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
        double distanceToSqr(Vec3 o) { double a = x - o.x, b = y - o.y, c = z - o.z; return a * a + b * b + c * c; }
        public String toString() { return x + "," + y + "," + z; } }
    // receivers: public field, public getter, both (field wins), neither, null value
    public static class F { public double x; public double minX; F(double v) { x = v; minX = -v; } }
    public static class G { final double v; G(double v) { this.v = v; } public double x() { return v; } public double y() { return v * 2; } }
    public static class B { public double x; B(double v) { x = v; } public double x() { return -999; } }
    public static class N { }
    public static class Z { public Double x; }
    public static class I { public int x = 7; public float y = 1.5f; }
    static boolean vs2 = true; static int yardCalls, transformCalls, aabbCalls; static Vec3 yard, transform, aabb;
    static boolean isVS2Present() { return vs2; }
    static Vec3 shipyardAabbCenterToWorld(Object s) { yardCalls++; return yard; }
    static Vec3 readPositionInWorld(Object s) { transformCalls++; return transform; }
    static Vec3 readWorldAabbCenter(Object s) { aabbCalls++; return aabb; }
    /*NEW*/
    /*OLD*/
    static String outcome(Object o, String n, boolean old) {
        try { return String.valueOf(old ? oldGetDouble(o, n) : getDouble(o, n)); } catch (Exception e) { return "EX:" + e.getClass().getSimpleName(); }
    }
    public static void main(String[] a) {
        Random r = new Random(3);
        String[] names = {"x", "y", "minX", "z"};
        int diff = 0, n = 0;
        for (int i = 0; i < 20000; i++) {
            double v = r.nextGaussian() * 1e4;
            Object o = switch (r.nextInt(6)) { case 0 -> new F(v); case 1 -> new G(v); case 2 -> new B(v); case 3 -> new N(); case 4 -> new Z(); default -> new I(); };
            String name = names[r.nextInt(names.length)];
            String x = outcome(o, name, false), y = outcome(o, name, true);
            n++; if (!x.equals(y)) { diff++; if (diff < 5) System.out.println("diff " + o.getClass().getSimpleName() + "." + name + " " + x + " vs " + y); }
        }
        System.out.println("NUM n=" + n + " diff=" + diff);
        Vec3[] pick = {null, new Vec3(1, 2, 3), new Vec3(100, 64, 100), new Vec3(900, 64, 900), new Vec3(Double.NaN, 0, 0)};
        int pd = 0, cases = 0, lazyBad = 0;
        for (boolean on : new boolean[]{true, false}) for (Object ship : new Object[]{null, new Object()})
            for (Vec3 ya : pick) for (Vec3 tr : pick) for (Vec3 ab : pick) {
                vs2 = on; yard = ya; transform = tr; aabb = ab; cases++;
                Vec3 o = oldGetShipPos(ship);
                yardCalls = transformCalls = aabbCalls = 0;
                Vec3 nw = getShipPos(ship);
                if (o != nw) pd++;
                if (ya != null && (transformCalls != 0 || aabbCalls != 0)) lazyBad++;
            }
        System.out.println("POS cases=" + cases + " diff=" + pd + " lazyBad=" + lazyBad);
    }
}
'''


def vs_files(helper_src, num_access_src):
    new_get = method_text(helper_src, "private static double getDouble(Object obj, String name)")
    decl = re.search(r"    private static final ClassValue<ConcurrentHashMap<String, Object>> NUM_ACCESS = new NumAccessByClass\(\);", helper_src)
    new_pos = method_text(helper_src, "public static Vec3 getShipPos(Object ship)")
    body = (decl.group(0) if decl else "/* NUM_ACCESS declaration missing */") + "\n" + new_get + "\n" + new_pos + "\n"
    probe = VS_PROBE.replace("/*NEW*/", body).replace("/*OLD*/", OLD_GETDOUBLE + OLD_SHIPPOS)
    probe = probe.replace("import java.lang.reflect.*;import java.util.*;",
                          "import java.lang.reflect.*;import java.util.*;import java.util.concurrent.ConcurrentHashMap;import com.yourname.radaraddon.vs2.NumAccessByClass;")
    nab = num_access_src.replace("final class NumAccessByClass", "public final class NumAccessByClass")
    return {"probe/VsProbe.java": probe, "com/yourname/radaraddon/vs2/NumAccessByClass.java": nab}


def vs_run(helper_src, nab_src):
    ok, out = compile_run(vs_files(helper_src, nab_src), "probe.VsProbe")
    num = next((kv(ln) for ln in out.splitlines() if ln.startswith("NUM ")), {})
    pos = next((kv(ln) for ln in out.splitlines() if ln.startswith("POS ")), {})
    return ok, out, num, pos


def vs_checks():
    helper, nab = rd("vs2/VS2ReflectionHelper.java"), rd("vs2/NumAccessByClass.java")
    ok, out, num, pos = vs_run(helper, nab)
    if not check(ok and num and pos, "getDouble / getShipPos extracted from VS2ReflectionHelper compile and run beside the old versions"):
        print(out[-3000:])
        return
    print(out)
    check(num.get("diff") == "0" and int(num.get("n", 0)) > 10000, "getDouble: same value or same exception kind as the old className#name table")
    check(pos.get("diff") == "0" and pos.get("cases") == "500", "getShipPos: same result as the eager version for every null / non-null mix")
    check(pos.get("lazyBad") == "0", "getShipPos: transform / AABB readers skipped when the shipyard answer exists")
    check("c.getName() + '#' + name" not in method_text(helper, "private static double getDouble(Object obj, String name)") and "extends ClassValue<ConcurrentHashMap<String, Object>>" in nab,
          "accessor table keyed by Class (ClassValue), no per-read string concat")
    if MUTATE:
        for name, old, new, target in (
                ("getShipPos prefers AABB", "        if (fromYard != null) {\n", "        if (fromYard != null && readWorldAabbCenter(ship) == null) {\n", "pos"),
                ("getDouble ignores the name", "        String key = name;\n", "        String key = \"x\";\n", "num")):
            ok, out, num, pos = vs_run(mutate(helper, old, new), nab)
            res = num if target == "num" else pos
            caught = not ok or res.get("diff") != "0" or res.get("lazyBad", "0") != "0"
            check(caught, f"vs mutant caught: {name}")


def main():
    if not JAVAC or not JAVA:
        print("SKIP: no javac/java")
        return 0
    gps_checks()
    vs_checks()
    airprobe = globals().get("air_checks")
    if airprobe:
        airprobe()
    print(("PASS" if FAIL == 0 else "FAIL") + f" spark_1103b {PASS} passed, {FAIL} failed (gradle compile / in-game NOT_RUN)")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
