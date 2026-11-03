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


# ---------------------------------------------------------------- airHeight worker prefetch
OLD_GENHEIGHT = """    static int genHeight(ServerLevel l,int x,int z,Heightmap.Types type){
        long key=(((long)(x>>2))<<32)^((z>>2)&0xffffffffL)^((long)type.ordinal()<<60);
        CampaignHeightMemo memo=GEN_CACHE.get(l);if(memo==null){memo=new CampaignHeightMemo(GEN_CACHE_LIMIT);GEN_CACHE.put(l,memo);}
        int hit=memo.get(key);if(hit!=CampaignHeightMemo.ABSENT)return hit;
        chargeProbe(l);
        int h=generator(l,x,z,type);
        memo.put(key,h);return h;
    }
    static void offerAir(ServerLevel l,double x,double z){}
"""

AIR_STUBS = {
    "net/minecraft/server/level/ServerLevel.java": "package net.minecraft.server.level; public class ServerLevel { public long time; public long getGameTime(){return time;} }",
    "net/minecraft/world/level/levelgen/Heightmap.java": """package net.minecraft.world.level.levelgen; public class Heightmap {
 public enum Types { WORLD_SURFACE_WG, WORLD_SURFACE, OCEAN_FLOOR_WG, OCEAN_FLOOR, MOTION_BLOCKING, MOTION_BLOCKING_NO_LEAVES } }""",
    # the worker side of AirHeightAhead, simulated: random latency, a full queue now and then, wrong answers in "bad" mode
    "com/yourname/radaraddon/ai/ship/AirHeightAhead.java": """package com.yourname.radaraddon.ai.ship;
import java.util.*; import net.minecraft.server.level.ServerLevel; import com.yourname.radaraddon.campaign.TerrainX;
public final class AirHeightAhead {
 public static String mode="on"; public static final Random LAT=new Random(77); public static final AirHeightPrefetch P=new AirHeightPrefetch(1);
 static final List<long[]> JOBS=new ArrayList<>(); public static long workerProbes;
 static final class Live implements java.util.function.IntBinaryOperator { ServerLevel l; public int applyAsInt(int x,int z){return TerrainX.surfaceGen(l,x,z);} }
 static final Live LIVE=new Live();
 public static int surface(ServerLevel l,int x,int z){ if(mode.equals("off"))return TerrainX.surfaceGen(l,x,z); pump(l.getGameTime()); LIVE.l=l; return P.answer(x,z,LIVE); }
 public static void offer(ServerLevel l,int x,int z){ if(mode.equals("off")||!P.wants(x,z))return; if(LAT.nextInt(20)==0)return; // queue full
  JOBS.add(new long[]{l.getGameTime()+LAT.nextInt(40),x,z}); P.offered(x,z); }
 public static void pump(long now){ for(Iterator<long[]> it=JOBS.iterator();it.hasNext();){long[] j=it.next();if(j[0]>now)continue;it.remove();workerProbes++;
   int x=(int)j[1],z=(int)j[2]; double h=TerrainX.noise(x,z,0); if(LAT.nextInt(60)==0)h=Double.NaN; if(mode.equals("bad")&&Math.floorMod(x*31+z,7)==0)h+=1; P.ready(x,z,h);} } }""",
}

AIR_DRIVER = r"""package com.yourname.radaraddon.campaign;
import java.util.*; import net.minecraft.server.level.ServerLevel; import net.minecraft.world.level.levelgen.Heightmap;
import com.yourname.radaraddon.ai.ship.AirHeightAhead;
public final class TerrainX {
 static long live; static final ServerLevel LEVEL=new ServerLevel();
 public static int noise(int x,int z,int type){long h=(x*0x9E3779B97F4A7C15L)^(z*0xC2B2AE3D27D4EB4FL)^(type*0x165667B19E3779F9L);h^=h>>>29;return 40+(int)Math.floorMod(h,180);}
 private static int generator(ServerLevel l,int x,int z,Heightmap.Types type){live++;return noise(x,z,type.ordinal());}
 static final java.util.Map<ServerLevel,CampaignHeightMemo> GEN_CACHE=new java.util.IdentityHashMap<>();static final int GEN_CACHE_LIMIT=4000;
 /*EXTRACTED*/
 public static void main(String[] a){
  AirHeightAhead.mode=a[0]; Random r=new Random(1103); int K=24, T=12000; long hash=1, charges=1;
  double[][] u=new double[K][5]; long[] at=new long[K]; for(int i=0;i<K;i++){u[i][0]=r.nextInt(20000)-10000;u[i][1]=r.nextInt(20000)-10000;double ang=r.nextDouble()*6.283;u[i][2]=Math.cos(ang);u[i][3]=Math.sin(ang);u[i][4]=60+r.nextInt(200);at[i]=-1000;}
  long deferred=0, probed=0, calls=0, airLive=0;
  for(int t=0;t<T;t++){ LEVEL.time=t; AirHeightAhead.pump(t);
   for(int i=0;i<K;i++){ double sp=u[i][4]/20; u[i][0]+=u[i][2]*sp; u[i][1]+=u[i][3]*sp;
    if(r.nextInt(400)==0){double ang=r.nextDouble()*6.283;u[i][2]=Math.cos(ang);u[i][3]=Math.sin(ang);}           // a turn
    if(t%2400<1200&&r.nextInt(3000)==0){u[i][0]=r.nextInt(20000)-10000;}                                        // a new patrol area
    if(t-at[i]<AIR_PROBE_TICKS)continue;
    int top=Integer.MIN_VALUE; boolean room=r.nextInt(10)!=0; double reach=u[i][4]*AIR_PROBE_TICKS/20d+60;
    if(r.nextInt(4)==0)top=100; // the async height service had the path
    else if(probeBudget(t)&&room){long l0=live;top=airHeight(LEVEL,u[i][0],u[i][1]);probed++;airLive+=live-l0;}
    else {offerAir(LEVEL,u[i][0],u[i][1]);deferred++;}
    if(top!=Integer.MIN_VALUE){at[i]=t;hash=hash*1000003+top;offerAir(LEVEL,u[i][0]+u[i][2]*(reach-60),u[i][1]+u[i][3]*(reach-60));}
   }
   // other genHeight users on the same memo (dry / roads / cities): random columns, some on aircraft cell centres
   for(int k=0;k<3;k++){int x=r.nextInt(20000)-10000,z=r.nextInt(20000)-10000;if(r.nextBoolean()){x=Math.floorDiv(x,64)*64+32;z=Math.floorDiv(z,64)*64+32;}
    Heightmap.Types ty=r.nextBoolean()?Heightmap.Types.WORLD_SURFACE_WG:Heightmap.Types.OCEAN_FLOOR_WG; hash=hash*1000003+genHeight(LEVEL,x,z,ty); calls++;}
   charges=charges*31+(probeTick==t?probes:0);
  }
  var p=com.yourname.radaraddon.ai.ship.AirHeightAhead.P;
  System.out.println("AIR mode="+a[0]+" hash="+hash+" charges="+charges+" live="+live+" airLive="+airLive+" probed="+probed+" deferred="+deferred+" calls="+calls
   +" served="+p.served+" checks="+p.checks+" mismatches="+p.mismatches+" off="+p.off()+" offered="+p.offered+" answered="+p.answered+" ready="+p.readySize()+" queued="+p.queuedSize()+" failed="+p.failed);
 } }
"""


def air_files(terrain_src, prefetch_src, old=False):
    parts = []
    for sig in ("static int genHeight(", "static void offerAir(", "static long memoKey(", "public static void chargeProbe(",
                "static boolean probeBudget(", "static int airHeight(", "public static int surfaceGen("):
        if old and sig in ("static int genHeight(", "static void offerAir(", "static long memoKey(", "public static int surfaceGen("):
            continue
        parts.append(method_text(terrain_src, sig))
    if old:  # the integrate-20261014 genHeight; surfaceGen only feeds the (unused) worker stub
        parts.append(OLD_GENHEIGHT)
        parts.append("    public static int surfaceGen(ServerLevel l,int x,int z){return generator(l,x,z,Heightmap.Types.WORLD_SURFACE_WG);}")
    consts = re.search(r"static final int AIR_PROBE_TICKS=\d+,AIR_CELL=\d+,PROBES_PER_TICK=\d+;", terrain_src).group(0)
    parts.append("    " + consts + "\n    private static long probeTick=-1;private static int probes;")
    files = dict(AIR_STUBS)
    files["com/yourname/radaraddon/campaign/TerrainX.java"] = AIR_DRIVER.replace("/*EXTRACTED*/", "\n".join(parts))
    files["com/yourname/radaraddon/campaign/CampaignHeightMemo.java"] = rd("campaign/CampaignHeightMemo.java")
    files["com/yourname/radaraddon/ai/ship/AirHeightPrefetch.java"] = prefetch_src
    return files


def air_run(mode, terrain_src=None, prefetch_src=None, old=False):
    terrain_src = terrain_src or rd("campaign/CampaignTerrain.java")
    prefetch_src = prefetch_src or rd("ai/ship/AirHeightPrefetch.java")
    ok, out = compile_run(air_files(terrain_src, prefetch_src, old), "com.yourname.radaraddon.campaign.TerrainX", [mode])
    return ok, out, next((kv(ln) for ln in out.splitlines() if ln.startswith("AIR ")), {})


def air_checks():
    ok0, out0, base = air_run("off", old=True)
    if not check(ok0 and base, "airHeight harness: the old genHeight (no worker) runs as the baseline"):
        print(out0[-3000:])
        return
    runs = {m: air_run(m) for m in ("off", "on", "bad")}
    for m, (ok, out, a) in runs.items():
        print(out.strip().splitlines()[-1] if out.strip() else out)
        if not ok or not a:
            print(out[-3000:])
    print("baseline", out0.strip().splitlines()[-1])
    on, off, bad = runs["on"][2], runs["off"][2], runs["bad"][2]
    same = lambda a: a.get("hash") == base.get("hash") and a.get("charges") == base.get("charges")
    check(same(off) and off.get("live") == base.get("live"), "new genHeight with the worker off = old genHeight (answers, probe charges, generator calls)")
    check(same(on), "worker on: every genHeight answer and every tick's probe charge equal the old run")
    lo, lb = int(on.get("airLive", 0)), int(base.get("airLive", 1))
    print(f"aircraft-probe generator columns on the server thread: old {lb} -> new {lo} ({100 * lo / max(1, lb):.0f} %), worker served {on.get('served')} checked {on.get('checks')}")
    check(lo < 0.8 * lb and int(on.get("live", 0)) < int(base.get("live", 0)) and on.get("mismatches") == "0" and on.get("off") == "false" and int(on.get("served", 0)) > 64,
          "worker on: fewer server-thread generator columns, self check never trips on a correct worker")
    check(int(on.get("ready", 9999)) <= 1024 and int(on.get("queued", 9999)) <= 1024 and int(on.get("failed", 0)) > 0, "answers / queue bounded, failed probes dropped")
    check(same(bad) and bad.get("off") == "true" and bad.get("mismatches") == "1", "a wrong worker: caught by the self check, answers still the old ones, worker off")
    if MUTATE:
        pf, ts = rd("ai/ship/AirHeightPrefetch.java"), rd("campaign/CampaignTerrain.java")
        muts = (
            ("no self check", "bad", None, ("		if (n > SELF_CHECK && n % CHECK_EVERY != 0) return w;", "		if (n > 0) return w;")),
            ("key ignores z", "on", None, ("		return ((long) x & 0x3FFFFFFL) | (((long) z & 0x3FFFFFFL) << 26);", "		return ((long) x & 0x3FFFFFFL);")),
            ("worker answer not charged", "on", ("        chargeProbe(l);\n        // PERF-2b", "        // PERF-2b"), None),
            ("worker answer not memoised", "on", ("        memo.put(key,h);return h;\n    }\n    /**", "        return h;\n    }\n    /**"), None),
        )
        for name, mode, tmut, pmut in muts:
            ok, out, a = air_run(mode, mutate(ts, *tmut) if tmut else ts, mutate(pf, *pmut) if pmut else pf)
            caught = not ok or not same(a) or a.get("mismatches") != "0" and mode == "on"
            check(caught, f"airHeight mutant caught: {name}")
    src = rd("campaign/CampaignTerrain.java")
    gh = method_text(src, "static int genHeight(")
    check(gh.index("chargeProbe(l);") < gh.index("AirHeightAhead.surface(l,x,z)") < gh.index("memo.put(key,h)"),
          "genHeight: charge, then (worker or live) column, then memo, as before")
    cs = method_text(src, "public static boolean clearStep(")
    check("else if(top==Integer.MIN_VALUE)offerAir(l,p.x,p.z);" in cs and "offerAir(l,p.x+flat.x*(reach-60),p.z+flat.z*(reach-60));" in cs,
          "clearStep offers the deferred cell and the next probe's cell (worker side only)")
    sd, sw = rd("ai/ship/ShipDepth.java"), rd("ai/ship/ShipDepthWorker.java")
    check("AirHeightAhead.ready(job);" in sd and "AirHeightAhead.forget(l);" in sd and "AirHeightAhead.clear();" in sd,
          "worker answers routed by kind; per-world state dropped with ShipDepth.forget / clear (level unload, server stop)")
    check("job.kind == ShipDepthJob.AIR ? Heightmap.Types.WORLD_SURFACE_WG : Heightmap.Types.OCEAN_FLOOR_WG" in sw, "worker builds the surface column for AIR jobs")
    ah = rd("ai/ship/AirHeightAhead.java")
    check("radaraddon.airHeightAhead" in ah and "ShipDepthWorker.capture(l)" in ah and "LIVE.level = null;" in ah,
          "off switch, RD-1 vanilla gate via ShipDepthWorker.capture, no Level kept after an answer")
    for rel in ("ai/ship/AirHeightPrefetch.java", "ai/ship/AirHeightAhead.java", "ai/ship/AirHeightLive.java"):
        body = re.sub(r"/\*.*?\*/|//[^\n]*", "", rd(rel), flags=re.S)
        check("->" not in body and "::" not in body and "class " not in body.split("class ", 1)[1], f"{rel}: top-level, no lambdas")


# ---------------------------------------------------------------- compile check (stubs) of the touched ai/ship classes
SHIP_STUBS = {
    "com/yourname/radaraddon/RadarAddonMod.java": "package com.yourname.radaraddon; public class RadarAddonMod { public static final L LOGGER=new L(); public static class L { public void warn(String f,Object... a){} } }",
    "com/yourname/radaraddon/campaign/CampaignTerrain.java": """package com.yourname.radaraddon.campaign; import net.minecraft.server.level.ServerLevel;
public class CampaignTerrain { public static int surfaceGen(ServerLevel l,int x,int z){return 0;} public static double seaFloorGen(ServerLevel l,int x,int z){return 0;}
 public static void chargeProbe(ServerLevel l){} public static double seaFloor(ServerLevel l,int x,int z,boolean p){return Double.NaN;} }""",
    "com/yourname/radaraddon/munition/terrain/AmmoVanillaHeightCapture.java": "package com.yourname.radaraddon.munition.terrain; public class AmmoVanillaHeightCapture { public static Object tryCapture(net.minecraft.server.level.ServerLevel l){return null;} }",
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level; public class ServerLevel { public long getGameTime(){return 0;} public net.minecraft.world.level.chunk.ChunkGeneratorHolder getChunkSource(){return null;}
 public net.minecraft.core.RegistryAccess registryAccess(){return null;} public long getSeed(){return 0;} public int getMinBuildHeight(){return 0;} public int getHeight(){return 0;} public int getSeaLevel(){return 63;} }""",
    "net/minecraft/world/level/chunk/ChunkGeneratorHolder.java": "package net.minecraft.world.level.chunk; public class ChunkGeneratorHolder { public Object getGenerator(){return null;} }",
    "net/minecraft/core/RegistryAccess.java": "package net.minecraft.core; public class RegistryAccess { public <T> HolderGetter<T> lookupOrThrow(Object key){return null;} }",
    "net/minecraft/core/Holder.java": "package net.minecraft.core; public interface Holder<T> { T value(); }",
    "net/minecraft/core/HolderGetter.java": "package net.minecraft.core; public interface HolderGetter<T> {}",
    "net/minecraft/core/registries/Registries.java": "package net.minecraft.core.registries; public class Registries { public static final Object NOISE=new Object(); }",
    "net/minecraft/world/level/LevelHeightAccessor.java": "package net.minecraft.world.level; public interface LevelHeightAccessor { static LevelHeightAccessor create(int a,int b){return null;} }",
    "net/minecraft/world/level/biome/BiomeSource.java": "package net.minecraft.world.level.biome; public class BiomeSource {}",
    "net/minecraft/world/level/levelgen/Heightmap.java": "package net.minecraft.world.level.levelgen; public class Heightmap { public enum Types { WORLD_SURFACE_WG, WORLD_SURFACE, OCEAN_FLOOR_WG, OCEAN_FLOOR, MOTION_BLOCKING, MOTION_BLOCKING_NO_LEAVES } }",
    "net/minecraft/world/level/levelgen/NoiseGeneratorSettings.java": "package net.minecraft.world.level.levelgen; public class NoiseGeneratorSettings {}",
    "net/minecraft/world/level/levelgen/RandomState.java": """package net.minecraft.world.level.levelgen; import net.minecraft.core.HolderGetter; import net.minecraft.world.level.levelgen.synth.NormalNoise;
public class RandomState { public static RandomState create(NoiseGeneratorSettings s,HolderGetter<NormalNoise.NoiseParameters> n,long seed){return null;} }""",
    "net/minecraft/world/level/levelgen/synth/NormalNoise.java": "package net.minecraft.world.level.levelgen.synth; public class NormalNoise { public static class NoiseParameters {} }",
    "net/minecraft/world/level/levelgen/NoiseBasedChunkGenerator.java": """package net.minecraft.world.level.levelgen; import net.minecraft.core.Holder; import net.minecraft.world.level.biome.BiomeSource; import net.minecraft.world.level.LevelHeightAccessor;
public class NoiseBasedChunkGenerator { public NoiseBasedChunkGenerator(BiomeSource b,Holder<NoiseGeneratorSettings> s){} public BiomeSource getBiomeSource(){return null;}
 public Holder<NoiseGeneratorSettings> generatorSettings(){return null;} public int getBaseHeight(int x,int z,Heightmap.Types t,LevelHeightAccessor h,RandomState r){return 0;} }""",
}


def ship_compile_check():
    files = dict(SHIP_STUBS)
    for p in sorted((SRC / "ai/ship").glob("*.java")):
        if p.name.startswith(("ShipDepth", "AirHeight")):
            files["com/yourname/radaraddon/ai/ship/" + p.name] = p.read_text(encoding="utf-8")
    nav = SRC / "ai/ship/nav/ShipDepthSource.java"
    if nav.exists():
        files["com/yourname/radaraddon/ai/ship/nav/ShipDepthSource.java"] = nav.read_text(encoding="utf-8")
    files["Main.java"] = "public class Main { public static void main(String[] a){ System.out.println(\"OK\"); } }"
    ok, out = compile_run(files, "Main")
    if not check(ok and "OK" in out, "javac (stubs): ShipDepth / ShipDepthWorker / ShipDepthJob / AirHeightAhead / AirHeightLive / AirHeightPrefetch compile"):
        print(out[-3000:])


def main():
    if not JAVAC or not JAVA:
        print("SKIP: no javac/java")
        return 0
    gps_checks()
    vs_checks()
    air_checks()
    ship_compile_check()
    print(("PASS" if FAIL == 0 else "FAIL") + f" spark_1103b {PASS} passed, {FAIL} failed (gradle compile / in-game NOT_RUN)")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
