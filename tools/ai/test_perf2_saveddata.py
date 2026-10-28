"""PERF-2 (spark kZXl54ZppQ, 10-28): radaraddon SavedData written off the server thread; RackLoadMap answers memoised.

Checks
1. javac run of the real AsyncSavedData against stub MC/Forge classes:
   - on the server thread of a running server the save is taken over: dirty cleared at once, the file written later
     with exactly the bytes vanilla's path would write ({"data": save(), DataVersion}), no .rtmp left behind;
   - the snapshot is detached: changing the data right after save() does not change what lands on disk;
   - a stopping server (not running) or a save off the server thread waits for queued writes, then leaves the save to
     vanilla (returns false); a clean data object is never taken over;
   - a failed write marks the data dirty again on the server thread.
2. The real RackLoadMap.nextBlock memo (cut from the source) against a table: same answers as the uncached table for
   random (block, item) pairs, null answers included, and each pair is resolved once.
3. Contracts: the mixin only takes radaraddon's own SavedData, is registered, and the new classes have no lambdas.
--old runs the checks on the integrate base and must fail.
Run: python tools/ai/test_perf2_saveddata.py [--old]
"""
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = "src/main/java/com/yourname/radaraddon/"
OLD = "--old" in sys.argv
BASE = "ec1042d8"
PASS = FAIL = 0


def rd(rel):
    if OLD:
        r = subprocess.run(["git", "show", BASE + ":" + rel], cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
        return r.stdout if r.returncode == 0 else ""
    p = ROOT / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


asd = rd(SRC + "world/AsyncSavedData.java")
mixin = rd(SRC + "mixin/perf/MixinSavedDataAsync.java")
rack = rd(SRC + "bread/cannon/RackLoadMap.java")
mixins = rd("src/main/resources/mixins.radaraddon.json")

# 3. Contracts.
check(bool(asd) and bool(mixin), "AsyncSavedData and its mixin present")
check('"perf.MixinSavedDataAsync"' in mixins, "mixin registered")
check('getName().startsWith("com.yourname.radaraddon.")' in mixin and "ci.cancel()" in mixin and "AsyncSavedData.save(self, file)" in mixin,
      "mixin takes over only radaraddon's own SavedData, and only when AsyncSavedData accepts")
check('"m_77757_(Ljava/io/File;)V"' in mixin and '"save(Ljava/io/File;)V"' in mixin, "dev and SRG names of SavedData.save(File)")
code = re.sub(r"/\*.*?\*/|//[^\n]*", "", asd, flags=re.S)
check(asd and "->" not in code and "::" not in code, "AsyncSavedData: no lambdas or method references (event subscriber)")
check("static final class" not in asd and "new Runnable()" not in asd, "AsyncSavedData: no nested or anonymous classes")

STUBS = {
"net/minecraft/nbt/Tag.java": "package net.minecraft.nbt; public interface Tag { Tag copy(); }",
"net/minecraft/nbt/CompoundTag.java": r'''package net.minecraft.nbt; import java.util.*;
public class CompoundTag implements Tag { public final TreeMap<String,Object> m=new TreeMap<>();
 public Tag put(String k,Tag v){m.put(k,v);return v;} public void putInt(String k,int v){m.put(k,v);}
 public CompoundTag copy(){CompoundTag c=new CompoundTag();for(var e:m.entrySet())c.m.put(e.getKey(),e.getValue() instanceof Tag t?t.copy():e.getValue());return c;}
 public String toString(){return m.toString();} }''',
"net/minecraft/nbt/NbtUtils.java": "package net.minecraft.nbt; public class NbtUtils { public static CompoundTag addCurrentDataVersion(CompoundTag t){t.putInt(\"DataVersion\",3465);return t;} }",
"net/minecraft/nbt/NbtIo.java": r'''package net.minecraft.nbt; import java.io.*; import java.nio.file.*;
public class NbtIo { public static volatile long delayMs; public static volatile String failName;
 public static void writeCompressed(CompoundTag t,File f) throws IOException {
  try{Thread.sleep(delayMs);}catch(InterruptedException e){}
  if(failName!=null&&f.getName().startsWith(failName))throw new IOException("disk full");
  Files.writeString(f.toPath(),t.toString()); } }''',
"net/minecraft/world/level/saveddata/SavedData.java": r'''package net.minecraft.world.level.saveddata; import net.minecraft.nbt.*;
public abstract class SavedData { private boolean dirty; public abstract CompoundTag save(CompoundTag t);
 public void setDirty(){setDirty(true);} public void setDirty(boolean d){dirty=d;} public boolean isDirty(){return dirty;}
 public void save(java.io.File f){ if(!isDirty())return; CompoundTag c=new CompoundTag(); c.put("data",save(new CompoundTag())); NbtUtils.addCurrentDataVersion(c);
  try{NbtIo.writeCompressed(c,f);}catch(java.io.IOException e){} setDirty(false);} }''',
"net/minecraft/server/MinecraftServer.java": r'''package net.minecraft.server; import java.util.*;
public class MinecraftServer { public boolean running=true; public Thread thread=Thread.currentThread(); public final List<Runnable> queued=Collections.synchronizedList(new ArrayList<>());
 public boolean isRunning(){return running;} public boolean isSameThread(){return Thread.currentThread()==thread;} public void execute(Runnable r){queued.add(r);} }''',
"net/minecraftforge/server/ServerLifecycleHooks.java": "package net.minecraftforge.server; public class ServerLifecycleHooks { public static net.minecraft.server.MinecraftServer server; public static net.minecraft.server.MinecraftServer getCurrentServer(){return server;} }",
"net/minecraftforge/event/server/ServerStoppedEvent.java": "package net.minecraftforge.event.server; public class ServerStoppedEvent {}",
"net/minecraftforge/eventbus/api/SubscribeEvent.java": "package net.minecraftforge.eventbus.api; public @interface SubscribeEvent {}",
"net/minecraftforge/fml/common/Mod.java": "package net.minecraftforge.fml.common; public @interface Mod { String value() default \"\"; @interface EventBusSubscriber { String modid() default \"\"; } }",
"com/yourname/radaraddon/RadarAddonMod.java": r'''package com.yourname.radaraddon; public class RadarAddonMod { public static final String MOD_ID="radaraddon";
 public static final Log LOGGER=new Log(); public static class Log { public int errors; public void error(String m,Object a,Object b){errors++;} public void warn(String m,Object a){} } }''',
}

HARNESS = r'''
import com.yourname.radaraddon.world.AsyncSavedData;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.server.ServerLifecycleHooks;
import java.io.File; import java.nio.file.*;
public class H {
 static int pass,fail; static void check(boolean c,String m){if(c)pass++;else{fail++;System.out.println("FAIL "+m);}}
 static class Data extends SavedData { int v; final CompoundTag live=new CompoundTag(); public CompoundTag save(CompoundTag t){CompoundTag in=new CompoundTag();in.putInt("v",v);t.put("inner",in);t.putInt("w",v*2);live.putInt("v",v);t.put("live",live);return t;} }
 static String vanilla(Data d){CompoundTag c=new CompoundTag();c.put("data",d.save(new CompoundTag()));NbtUtils.addCurrentDataVersion(c);return c.toString();}
 public static void main(String[] a) throws Exception {
  Path dir=Files.createTempDirectory("p2"); MinecraftServer srv=new MinecraftServer(); ServerLifecycleHooks.server=srv;
  Data d=new Data(); d.v=7; d.setDirty(); File f=dir.resolve("radaraddon_x.dat").toFile();
  String expect=vanilla(d);
  NbtIo.delayMs=150;
  boolean took=AsyncSavedData.save(d,f);
  check(took,"running server, server thread: save taken over");
  check(!d.isDirty(),"dirty cleared at once (as vanilla)");
  d.v=99; d.live.putInt("v",99);           // changed right after the save, including NBT the data hands out by reference
  check(!f.exists(),"file written later, not on the server thread");
  AsyncSavedData.drain(); NbtIo.delayMs=0;
  check(f.exists()&&Files.readString(f.toPath()).equals(expect),"bytes on disk = vanilla's for the state at save time: "+(f.exists()?Files.readString(f.toPath()):"none"));
  check(!new File(dir.toFile(),"radaraddon_x.dat.rtmp").exists(),"no temp file left");
  check(!AsyncSavedData.save(d,f),"clean data is not taken over");
  // stopping server: queued writes land first, then vanilla runs
  d.setDirty(); NbtIo.delayMs=300; File g=dir.resolve("radaraddon_y.dat").toFile();
  Data e=new Data(); e.v=3; e.setDirty(); String eExpect=vanilla(e);
  check(AsyncSavedData.save(e,g),"second file queued");
  srv.running=false; long t0=System.nanoTime();
  boolean late=AsyncSavedData.save(d,f);
  check(!late,"stopping server: left to vanilla");
  check(g.exists()&&Files.readString(g.toPath()).equals(eExpect),"queued write finished before vanilla's final save");
  check((System.nanoTime()-t0)/1e6>=200,"final save waited for the queue");
  srv.running=true; NbtIo.delayMs=0;
  // off the server thread
  final boolean[] off={true}; Thread th=new Thread(new Runnable(){public void run(){d.setDirty();off[0]=AsyncSavedData.save(d,f);}}); th.start(); th.join();
  check(!off[0],"save off the server thread left to vanilla");
  // failed write: marked dirty again on the server thread
  Data b=new Data(); b.v=1; b.setDirty(); NbtIo.failName="radaraddon_bad"; File bf=dir.resolve("radaraddon_bad.dat").toFile();
  int errs=RadarAddonMod.LOGGER.errors;
  check(AsyncSavedData.save(b,bf),"failing file queued"); AsyncSavedData.drain();
  check(RadarAddonMod.LOGGER.errors==errs+1,"failure logged");
  check(!b.isDirty()&&srv.queued.size()==1,"retry mark handed to the server thread");
  srv.queued.get(0).run();
  check(b.isDirty(),"data dirty again after the server runs the mark: next autosave retries");
  System.out.println("harness pass="+pass+" fail="+fail);
  System.exit(fail==0?0:1);
 }
}
'''

MEMO_HARNESS = r'''
import java.util.*;
public class M {
 static class Block{final int id;Block(int i){id=i;}} static class Item{final int id;Item(int i){id=i;}}
 static int calls; static Map<Long,Integer> resolved=new HashMap<>();
 static Block[] B=new Block[40]; static Item[] I=new Item[30];
 static Block nextBlockUncached(Block cur,Item item){calls++;resolved.merge(((long)cur.id<<32)|item.id,1,Integer::sum);return table(cur,item);}
 static Block table(Block cur,Item item){int h=(cur.id*31+item.id*17)%7;return h<3?null:B[(cur.id+item.id)%B.length];}
 %MEMO%
 public static void main(String[] a){
  for(int i=0;i<B.length;i++)B[i]=new Block(i);for(int i=0;i<I.length;i++)I[i]=new Item(i);
  Random r=new Random(5);int bad=0,nulls=0;
  for(int k=0;k<20000;k++){Block b=B[r.nextInt(B.length)];Item it=I[r.nextInt(I.length)];Block got=nextBlock(b,it);if(got!=table(b,it))bad++;if(got==null)nulls++;}
  boolean once=resolved.values().stream().allMatch(v->v==1);
  System.out.println("bad="+bad+" nulls="+nulls+" once="+once+" pairs="+resolved.size()+" calls="+calls);
  System.exit(bad==0&&nulls>0&&once?0:1);
 }
}
'''


def javac_run(tmp, files, main, cp):
    out = tmp / "out"
    out.mkdir(exist_ok=True)
    r = subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-nowarn", "-d", str(out)] + [str(f) for f in files],
                       capture_output=True, text=True)
    if r.returncode != 0:
        return False, r.stdout + r.stderr
    r = subprocess.run(["java", "-cp", str(out), main], capture_output=True, text=True, timeout=120)
    return r.returncode == 0, r.stdout + r.stderr


tmp = Path(tempfile.mkdtemp(prefix="perf2_"))
try:
    if asd:
        files = []
        for rel, text in STUBS.items():
            p = tmp / "src" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(p)
        p = tmp / "src/com/yourname/radaraddon/world/AsyncSavedData.java"
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(asd, encoding="utf-8")
        files.append(p)
        h = tmp / "src/H.java"
        h.write_text(HARNESS, encoding="utf-8")
        files.append(h)
        ok, out = javac_run(tmp, files, "H", None)
        print(out.strip().splitlines()[-1] if out.strip() else "(no output)")
        if not ok:
            print(out)
        check(ok, "AsyncSavedData harness")
    else:
        check(False, "AsyncSavedData present for the harness")

    m = re.search(r"(private static final java\.util\.concurrent\.ConcurrentHashMap<Item.*?)\n\t@Nullable\n\tstatic Block nextBlockUncached", rack, re.S)
    if m:
        memo = m.group(1).replace("@Nullable", "")
        mt = tmp / "memo"
        mt.mkdir()
        (mt / "M.java").write_text(MEMO_HARNESS.replace("%MEMO%", memo), encoding="utf-8")
        ok, out = javac_run(mt, [mt / "M.java"], "M", None)
        print(out.strip())
        check(ok, "RackLoadMap memo: same answers (null included), each pair resolved once")
    else:
        check(False, "RackLoadMap memo present")
    check("static Block nextBlockUncached(Block cur, Item item) {\n\t\tif (cur == MianbaosModernwarfareModBlocks.RACK.get()" in rack,
          "the uncached table is the old nextBlock body, unchanged")
finally:
    shutil.rmtree(tmp, ignore_errors=True)

print(f"test_perf2_saveddata: pass={PASS} fail={FAIL}" + (" (--old)" if OLD else ""))
sys.exit(0 if (FAIL == 0) != OLD else 1)
