"""Compare production town scheduling loops on deterministic, resident chunks.

Only the block cost, world and lease boundary are simulated. No Forge timings.
Run with the baseline commit as argument, from a Git checkout with JDK 17.
"""
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[3]
BASE = Path("src/main/java/com/yourname/radaraddon/campaign")


def read(rev, name):
    rel = BASE / (name + ".java")
    if rev:
        return subprocess.check_output(["git", "show", rev + ":" + rel.as_posix()], cwd=ROOT).decode()
    return (ROOT / rel).read_text(encoding="utf8")


def section(text, start, stop):
    i = text.index(start)
    return text[i:text.index(stop, i)]


def run(rev):
    build = read(rev, "CampaignCityBuild")
    work = read(rev, "CampaignCityWork")
    fell = read(rev, "CampaignCityFelling")
    budget = read(rev, "MainlandBudget")
    loop = section(build, "        CampaignRoadGround ground = new CampaignRoadGround(l);\n        boolean[] done", "        // CITY-28: the freight line")
    step = section(fell, "    int step(CampaignCityFellWorld", "\n    }") + "\n    }"
    tail = section(work, "        list[0] = at;", "        return written;")
    cap = "MainlandBudget.cityNanos(10,false,false)" if "cityNanos" in budget else "1_000_000L"
    src = TEMPLATE.replace("LOOP", loop.replace("System.nanoTime()", "elapsed")).replace("STEP_BODY", step)
    src = src.replace("TAIL", tail).replace("LIMIT_VALUE", cap)
    with tempfile.TemporaryDirectory() as path:
        d = Path(path)
        (d/"Check.java").write_text(src, encoding="utf8")
        (d/"MainlandBudget.java").write_text(budget, encoding="utf8")
        subprocess.run(["javac", "-encoding", "UTF-8", "-d", path, "Check.java", "MainlandBudget.java"], cwd=d, check=True)
        return subprocess.check_output(["java", "-cp", path, "com.yourname.radaraddon.campaign.Check"], text=True)


TEMPLATE = r"""
package com.yourname.radaraddon.campaign;
import java.util.*;
import java.util.function.IntFunction;
class Check {
 static long elapsed, limit;
 static int unit;
 static final long TICK_NANOS = 2000000;
 static class CampaignConstruction {
  static boolean moreCityWork(){return elapsed < limit;}
  static boolean cityWork(Level l){return moreCityWork();}
 }
 static class Level { Level getChunkSource(){return this;} Object getChunkNow(int x,int z){return this;} }
 static class ChunkPos {static int getX(long c){return (int)c;} static int getZ(long c){return 0;}}
 static class BlockPos extends ChunkPos {static int getY(long c){return 0;} static long asLong(int x,int y,int z){return 0;}}
 static class CampaignRoadGround {CampaignRoadGround(Level l){}}
 static class CampaignCityLock {static int writing;}
 static class CampaignFarPreparation {static void changed(Level l,int x,int z){}}
 static class CampaignRoadJournal {Map<Long,Long> placed=new HashMap<>();}
 record CampaignCityPondStep(int writes){}
 static class Data {List<Set<Long>> chunks=List.of(new HashSet<>()); Set<Long>[] doneChunks=new Set[]{chunks.get(0)};void setDirty(){}}
 static class CampaignCityFellWorld {
  boolean loaded(int x,int z){return true;} int top(int x,int z){elapsed+=50;return 0;}
  int get(int x,int y,int z){return 0;} boolean natural(int x,int y,int z){return true;}
 }
 static class CampaignCityFellLevel extends CampaignCityFellWorld {CampaignCityFellLevel(Level l,boolean remote){}}
 static class CampaignCityFelling {
  int stage,at; int[] low=new int[256]; long[] list;
  static final int COLUMNS=32,FELL=128;
  CampaignCityFelling(CampaignCityWork w,long c){}
  boolean done(){return stage>=3;}
  boolean part(int b){return false;}
  long[] canopy(Object... args){return new long[0];}
  int fell(Object... args){throw new AssertionError();}
STEP_BODY
 }
 static class CampaignCityWork {
  CampaignCityWork far=this,plan=this; List<String> palette=List.of("stone");
  boolean remoteWriting,loaded=true; int claims;
  List<Long> order=new ArrayList<>(); Map<Long,int[]> chunks=new HashMap<>();
  Map<Long,CampaignCityFelling> felling=new HashMap<>();
  boolean claimWrite(Level l,List<Long> o,int at,Set<Long> done){return claim(l,o.get(at));}
  void wrote(Level l,List<Long> o,int at){release(l);}
  boolean claim(Level l,long c){claims++;return loaded;} void release(Level l){}
  void reshape(Object...args){} void releasePondDependencies(){}
  CampaignCityPondStep resumePendingPond(Object...args){return null;}
  String state(int id){return "stone";}
  int write(Level l,CampaignRoadJournal journal,CampaignRoadGround g,long chunk,int budget,IntFunction<String> stateOf,boolean[] done,Set<Long> finished){
   int[] list=chunks.get(chunk); int at=list[0],written=0;done[0]=false;
   while(at<list.length-1 && written<budget && elapsed<limit){written++;at++;elapsed+=unit;}
TAIL
   return written;
  }
 }
 static String state(String s){return s;}
 static int tick(Level l,Data cd,CampaignCityWork w,CampaignRoadJournal j,int budget){
  int zone=0;boolean remote=true;
LOOP
  return written;
 }
 public static void main(String[] args){
  limit=LIMIT_VALUE;
  for(int cost:new int[]{500,3000,10000})for(int size:new int[]{128,512,2048}){
   unit=cost; Level l=new Level();Data cd=new Data();CampaignCityWork w=new CampaignCityWork();CampaignRoadJournal j=new CampaignRoadJournal();
   for(long c=0;c<128;c++){w.order.add(c);w.chunks.put(c,new int[size+1]);}
   int budget=MainlandBudget.blocks(128,true), ticks=0,sum=0,peak=0;
   w.loaded=false;
   if(tick(l,cd,w,j,budget)!=0||w.claims!=1)throw new AssertionError("blocked");
   w.loaded=true;
   while(cd.doneChunks[0].size()<128){
    elapsed=0;int n=tick(l,cd,w,j,budget);
    if(n>budget||++ticks>10000||elapsed>limit+15000)throw new AssertionError("slice");
    sum+=n;peak=Math.max(peak,n);
   }
   if(sum!=128*size)throw new AssertionError("lost writes");
   System.out.println(cost+" "+size+" "+ticks+" "+peak);
  }
 }
}
"""

if __name__ == "__main__":
    baseline = run(sys.argv[1]).splitlines()
    candidate = run(None).splitlines()
    for old, new in zip(baseline, candidate, strict=True):
        cost, size, a, _ = map(int, old.split())
        _, _, b, peak = map(int, new.split())
        print(f"{cost} ns/block {size} blocks/chunk {a} -> {b} ticks, {a/b:.2f}x, peak {peak}")
