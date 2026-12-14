"""Run with Python 3 and Java 17. Pass a fastutil jar/classpath or @javac-args containing -cp."""
import subprocess
import sys
import tempfile
from pathlib import Path

root = Path("src/main/java/com/yourname/radaraddon")
dh = root / "dhground"
client = dh / "client"


def method(src, name):
    start = src.index(name)
    return src[start:src.index("\n    }", start) + 6]


def selector(fine):
    name = "Client" if fine else "Coarse"
    src = (client / f"DhGroundObject{name}.java").read_text(encoding="utf8")
    scan = method(src, "private static void startBuild()" if fine else "private static void start()")
    scan = scan[scan.index("{"):scan.index("if (!Double.isFinite(best))")]
    coverage = (method(src, "private static double groupScore") if fine else
                method(src, "private static boolean externallyCovered(long key)") +
                method(src, "private static boolean externallyCovered(long key,"))
    return ("static class " + name + " {\n" + method(src, "private static double distance(") +
            coverage.replace("DhGroundObjectClient.", "") + "\nstatic long pick() " + scan +
            "return Double.isFinite(best) ? nearest : NONE; } }")


test = """
import java.util.*;
import it.unimi.dsi.fastutil.longs.*;
import com.yourname.radaraddon.debug.CombatPerfProbe;
public class PageCheck {
    static final long NONE = Long.MIN_VALUE;
    record Vec3(double x, double z) {}
    static Vec3 camera;
    static int mode;
    static long probes;
    static final Set<Long> DIRTY = new LinkedHashSet<>(), WAITING = new HashSet<>(), WAITING_ROOM = WAITING;
    static final Map<Long, Boolean> LIVE = new HashMap<>();
    static final Long2ObjectLinkedOpenHashMap<Boolean> CACHE = new Long2ObjectLinkedOpenHashMap<>();
    static boolean hasPriorityCoverage() { return mode != 0; }
    static boolean ownsColumn(int x, int z) {
        probes++;
        return mode == 1 || (mode > 1 && Math.floorMod(37*x+z, mode) != 0);
    }
    static class DhGroundObjectChunk {
        KEYS
    }
    FINE
    COARSE

    static long reference(List<Long> keys, int n) {
        double best = Double.POSITIVE_INFINITY;
        long winner = NONE;
        for(long k:keys) {
            int x=DhGroundObjectChunk.x(k)*n, z=DhGroundObjectChunk.z(k)*n;
            boolean any=false, all=hasPriorityCoverage();
            for(int i=0;i<n && all;i++) for(int j=0;j<n;j++) {
                if(!CACHE.containsKey(DhGroundObjectChunk.key(x+i,z+j))) continue;
                any=true;
                if(!ownsColumn(x+i,z+j)) { all=false; break; }
            }
            if(any && all) continue;
            double score = n==4 ? Client.distance(k,camera)
                    : Coarse.distance(k,camera)+(LIVE.containsKey(k)?1e12:0);
            if(score<best) { best=score; winner=k; }
        }
        return winner;
    }
    public static void main(String[] args) {
        Random rand=new Random(42);
        int checked=0;
        for(int n:new int[]{4,16}) {
            List<Long> keys=new ArrayList<>();
            CACHE.clear(); LIVE.clear();
            for(int x=-8;x<8;x++) for(int z=-8;z<8;z++) {
                long k=DhGroundObjectChunk.key(x,z);
                keys.add(k);
                if(rand.nextBoolean()) LIVE.put(k,true);
                if(rand.nextInt(10)==0) continue;
                for(int i=0;i<n;i++) for(int j=0;j<n;j++)
                    if(rand.nextBoolean()) CACHE.put(DhGroundObjectChunk.key(x*n+i,z*n+j),Boolean.TRUE);
            }
            long before=0,after=0;
            for(int m:new int[]{0,1,2,11,67,191}) for(int trial=0;trial<64;trial++) {
                mode=m;
                camera=trial==0 ? new Vec3(0,0) : new Vec3(rand.nextInt(3000)-1500,rand.nextInt(3000)-1500);
                Collections.shuffle(keys,rand);
                DIRTY.clear(); WAITING.clear(); DIRTY.addAll(keys);
                probes=0;
                long want=reference(keys,n);
                before+=probes; probes=0;
                long got=n==4?Client.pick():Coarse.pick();
                after+=probes;
                if(got!=want) throw new AssertionError(n+" "+mode+" "+trial);
                checked++;
            }
            if(after>=before) throw new AssertionError();
            System.out.println(n+"x"+n+" ownership checks "+before+" -> "+after);
        }
        var p=new long[CombatPerfProbe.WIDTH+2];
        if(CombatPerfProbe.CSV.split(",").length!=p.length-2) throw new AssertionError();
        CombatPerfProbe.enable(true);
        CombatPerfProbe.max(CombatPerfProbe.CLIENT_TICK_MAX_NS,30);
        CombatPerfProbe.max(CombatPerfProbe.CLIENT_TICK_MAX_NS,10);
        CombatPerfProbe.add(CombatPerfProbe.CLIENT_TICK_ALLOC_BYTES,100);
        CombatPerfProbe.add(CombatPerfProbe.CLIENT_TICK_ALLOC_BYTES,40);
        CombatPerfProbe.drain(p,1);
        if(p[49]!=30 || p[50]!=140) throw new AssertionError();
        CombatPerfProbe.enable(false);
        CombatPerfProbe.count(CombatPerfProbe.CHUNK_PACKET_COUNT);
        CombatPerfProbe.drain(p,1);
        if(Arrays.stream(p).sum()!=0) throw new AssertionError();
        System.out.println(checked+" selections and CSV counters OK");
    }
}
"""
chunk = (dh / "DhGroundObjectChunk.java").read_text(encoding="utf8")
keys = "\n".join(line for line in chunk.splitlines() if "public static" in line and
                 any(k in line for k in ("long key(int", "int x(long", "int z(long")))
with tempfile.TemporaryDirectory() as tmp:
    src = Path(tmp) / "PageCheck.java"
    src.write_text(test.replace("KEYS", keys).replace("FINE", selector(True))
                   .replace("COARSE", selector(False)), encoding="utf8")
    cp = sys.argv[1]
    if cp.startswith("@"):
        cp = Path(cp[1:]).read_text().split('"')[1]
    import os
    cp = os.pathsep.join(x for x in cp.split(os.pathsep) if "fastutil" in x.lower())
    subprocess.run(["javac", "-proc:none", "-cp", cp, "-d", tmp, "-encoding", "UTF-8",
                    str(src), str(root / "debug/CombatPerfProbe.java")], check=True)
    subprocess.run(["java", "-cp", tmp + os.pathsep + cp, "PageCheck"], check=True)
