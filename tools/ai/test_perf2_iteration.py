"""PERF-2 part 2 (spark XdITLvbybL / 5hSba3Tk3z, 10-28): cheaper iteration, same results.

Checks
1. DenseLongSet (real class, fastutil from the gradle cache) against java.util.HashSet over 200k random add / remove /
   contains: same answers, same members, same size.
2. SeenTerrainSort against Arrays.sort: keys ascending and every height still with its key, for random sizes incl. 0-20.
3. SeenTerrainAtlas.rebuildFreeze: the method body cut from the current source and from the integrate base, run on the
   same random atlases (colliding pack() keys, up to 49152 cells): identical keys and heights.
4. ChunkHolderIndex keeps its sets in DenseLongSet and walks them by index (test_chunk_index.py runs the index itself).
Run: python tools/ai/test_perf2_iteration.py
"""
from pathlib import Path
import glob
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = "src/main/java/com/yourname/radaraddon/"
BASE = "ec1042d8"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def rd(rel, rev=None):
    if rev:
        r = subprocess.run(["git", "show", rev + ":" + rel], cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
        return r.stdout if r.returncode == 0 else ""
    return (ROOT / rel).read_text(encoding="utf-8")


def body(src):
    m = re.search(r"private static SeenTerrainSlice rebuildFreeze\(long dimKey\) \{\n(.*?)\n    \}\n", src, re.S)
    return m.group(1) if m else None


idx = rd(SRC + "world/ChunkHolderIndex.java")
check("private final DenseLongSet full = new DenseLongSet();" in idx and "private final DenseLongSet ticking = new DenseLongSet();" in idx,
      "ChunkHolderIndex keeps full / ticking in DenseLongSet")
check("set.get(i)" in idx and "full.get(i)" in idx and "full.iterator()" not in idx, "index sets walked by position")
new_body, old_body = body(rd(SRC + "radar/SeenTerrainAtlas.java")), body(rd(SRC + "radar/SeenTerrainAtlas.java", BASE))
check(new_body is not None and old_body is not None, "rebuildFreeze bodies found (current and base)")
check(new_body is not None and "map.get(" not in new_body, "rebuild no longer looks each key up again")

jars = sorted(glob.glob(os.path.expanduser("~/.gradle/caches/modules-2/files-2.1/it.unimi.dsi/fastutil/*/*/fastutil-*.jar")))
HARNESS = r'''
import java.util.*; import java.util.concurrent.*;
public class H {
 static int pass,fail; static void check(boolean c,String m){if(c)pass++;else{fail++;System.out.println("FAIL "+m);}}
 public static void main(String[] a) throws Exception {
  Random r=new Random(11);
  // 1 DenseLongSet
  var d=new com.yourname.radaraddon.world.DenseLongSetProbe(); HashSet<Long> ref=new HashSet<>(); boolean same=true;
  for(int i=0;i<200000;i++){long v=r.nextInt(5000)-2500L+((long)r.nextInt(4)<<32);int op=r.nextInt(3);
   if(op==0)same&=d.add(v)==ref.add(v); else if(op==1)same&=d.remove(v)==ref.remove(v); else same&=d.contains(v)==ref.contains(v);}
  long[] got=d.toLongArray(); HashSet<Long> mem=new HashSet<>(); for(long v:got)mem.add(v);
  check(same,"DenseLongSet answers = HashSet answers");
  check(mem.equals(ref)&&got.length==ref.size()&&d.size()==ref.size(),"DenseLongSet members and size = HashSet's");
  // 2 sort
  boolean sorted=true;
  for(int t=0;t<400;t++){int n=t<21?t:r.nextInt(3000);long[] k=new long[n];short[] h=new short[n];HashMap<Long,Short> m=new HashMap<>();
   HashSet<Long> seen=new HashSet<>();for(int i=0;i<n;i++){long v;do{v=r.nextLong()%100000;}while(!seen.add(v));k[i]=v;h[i]=(short)r.nextInt(30000);m.put(v,h[i]);}
   com.yourname.radaraddon.radar.SeenTerrainSortProbe.sort(k,h,n);
   for(int i=0;i<n;i++){if(i>0&&k[i-1]>=k[i])sorted=false;if(m.get(k[i])!=h[i])sorted=false;}}
  check(sorted,"SeenTerrainSort: ascending keys, heights kept with their keys");
  // 3 rebuild old vs new
  boolean eq=true;int cells=0;
  for(int t=0;t<30;t++){ConcurrentHashMap<Long,int[]> map=new ConcurrentHashMap<>();int n=t==0?0:t<5?r.nextInt(50):r.nextInt(49152);int span=(int)Math.sqrt(Math.max(1,n))+3;
   for(int i=0;i<n;i++){int cx=r.nextInt(span)-span/2,cz=r.nextInt(span)-span/2;map.put((((long)cx)<<32)^(cz&0xFFFFFFFFL),new int[]{r.nextInt(400)-64+(t%3==0?70000:0),i});}
   cells+=map.size();
   Rebuild.Slice o=Rebuild.oldBuild(map),w=Rebuild.newBuild(map);
   if(!Arrays.equals(o.keys,w.keys)||!Arrays.equals(o.h,w.h))eq=false;}
  check(eq,"rebuildFreeze: current = base on 30 random atlases ("+cells+" cells, colliding keys)");
  System.out.println("harness pass="+pass+" fail="+fail);System.exit(fail==0?0:1);
 }
}
'''
REBUILD = r'''
import java.util.*; import java.util.concurrent.*;
public class Rebuild {
 static final class Slice{final long[] keys;final short[] h;Slice(long[] k,short[] h){keys=k;this.h=h;} static final Slice EMPTY=new Slice(new long[0],new short[0]);}
 static final class SeenTerrainSort{static void sort(long[] k,short[] h,int n){com.yourname.radaraddon.radar.SeenTerrainSortProbe.sort(k,h,n);}}
 static ConcurrentHashMap<Long,int[]> MAP;
 static final class BY_DIM_{ static ConcurrentHashMap<Long,int[]> get(long d){return MAP;} }
 static Slice oldBuild(ConcurrentHashMap<Long,int[]> m){MAP=m;return oldRebuild(0);}
 static Slice newBuild(ConcurrentHashMap<Long,int[]> m){MAP=m;return newRebuild(0);}
 private static Slice oldRebuild(long dimKey){
%OLD%
 }
 private static Slice newRebuild(long dimKey){
%NEW%
 }
}
'''

tmp = Path(tempfile.mkdtemp(prefix="perf2it_"))
try:
    if jars and new_body and old_body:
        src = tmp / "src"
        (src / "com/yourname/radaraddon/world").mkdir(parents=True)
        (src / "com/yourname/radaraddon/radar").mkdir(parents=True)
        dense = rd(SRC + "world/DenseLongSet.java").replace("final class DenseLongSet", "public final class DenseLongSetProbe") \
            .replace("DenseLongSet()", "public DenseLongSetProbe()").replace("    boolean ", "    public boolean ").replace("    int size()", "    public int size()") \
            .replace("    long get(", "    public long get(").replace("    long[] toLongArray", "    public long[] toLongArray")
        (src / "com/yourname/radaraddon/world/DenseLongSetProbe.java").write_text(dense, encoding="utf-8")
        sort = rd(SRC + "radar/SeenTerrainSort.java").replace("final class SeenTerrainSort", "public final class SeenTerrainSortProbe") \
            .replace("private SeenTerrainSort()", "private SeenTerrainSortProbe()").replace("    static void sort", "    public static void sort")
        (src / "com/yourname/radaraddon/radar/SeenTerrainSortProbe.java").write_text(sort, encoding="utf-8")
        fix = lambda b: b.replace("BY_DIM.get(dimKey)", "BY_DIM_.get(dimKey)").replace("SeenTerrainSlice.EMPTY", "Slice.EMPTY") \
            .replace("new SeenTerrainSlice(", "new Slice(").replace("Map.Entry", "java.util.Map.Entry")
        (src / "Rebuild.java").write_text(REBUILD.replace("%OLD%", fix(old_body)).replace("%NEW%", fix(new_body)), encoding="utf-8")
        (src / "H.java").write_text(HARNESS, encoding="utf-8")
        out = tmp / "out"
        files = [str(p) for p in src.rglob("*.java")]
        r = subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-nowarn", "-cp", jars[-1], "-d", str(out)] + files,
                           capture_output=True, text=True)
        if r.returncode:
            print(r.stdout + r.stderr)
        check(r.returncode == 0, "harness compiles")
        if r.returncode == 0:
            r = subprocess.run(["java", "-cp", str(out) + os.pathsep + jars[-1], "H"], capture_output=True, text=True, timeout=300)
            print((r.stdout + r.stderr).strip())
            check(r.returncode == 0, "harness passes")
    else:
        check(False, "fastutil jar and both rebuild bodies available")
finally:
    shutil.rmtree(tmp, ignore_errors=True)

print(f"test_perf2_iteration: pass={PASS} fail={FAIL}")
sys.exit(0 if FAIL == 0 else 1)
