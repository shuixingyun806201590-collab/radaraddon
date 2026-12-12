"""Compare actual campaign queue admission on synthetic asynchronous chunks; no world generation."""
import sys
from pathlib import Path
import subprocess
import tempfile

from run_checks import ROOT, P, files, stubs

PROBE = """
package com.yourname.radaraddon.campaign;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
class Probe {
 public static void main(String[] args) throws Exception {
  for(int ms:new int[]{10,18,30,40}) {
   CampaignConstruction.stopped(new ServerStoppedEvent());
   ServerLevel l=new ServerLevel();l.server.mspt=ms;
   UUID id=UUID.randomUUID();
   int next=0,max=0;
   while(next<64 && l.server.tick<1500) {
    TickEvent.ServerTickEvent e=new TickEvent.ServerTickEvent();
    e.phase=TickEvent.Phase.START; CampaignConstruction.onTick(e);
    CampaignConstruction.beginCities(l,true);
    if(CampaignConstruction.cityTurn(l,true) && CampaignConstruction.ADMIT(l)) {
     // Each group models one verification window. The original used single claims.
     do {
     int end=next+WINDOW;
     boolean ready=true;
     for(int i=next;i<end;i++)ready &= CampaignConstruction.prepare(l,id,ChunkPos.asLong(i,0));
     if(!ready)break;
     CampaignConstruction.release(l,id);next=end;
     }while(next<64 && CampaignConstruction.moreCityWork());
    }
    CampaignConstruction.endCities();
    e.phase=TickEvent.Phase.END;
    CampaignConstruction.onTick(e);
    long stop=System.nanoTime()+500000000;
    while(l.cache.issued<next+l.cache.tickets.size() && System.nanoTime()<stop)Thread.sleep(1);
    max=Math.max(max,l.cache.tickets.size());l.cache.finish(); l.server.tick++;
   }
   if(!l.cache.tickets.isEmpty() || (ms<=32 && next!=64) || (ms==40 && l.cache.issued!=0))throw new AssertionError();
   System.out.println(ms+"ms: "+next+" chunks ticks="+l.server.tick+" peak="+max);
  }
 }
}
"""
for rev in [sys.argv[1], None]:
    with tempfile.TemporaryDirectory() as path:
        d=Path(path)
        for name,src in stubs.items():
            f=d/name
            f.parent.mkdir(parents=True,exist_ok=True)
            f.write_text(src,encoding="utf8")
        for n in files:
            rel="src/main/java/"+P+n+".java"
            f=d/(P+n+".java")
            f.parent.mkdir(parents=True,exist_ok=True)
            f.write_bytes(subprocess.check_output(["git","show",rev+":"+rel],cwd=ROOT) if rev else (ROOT/rel).read_bytes())
        pipeline="cityAdmitted" in (d/(P+"campaign/CampaignConstruction.java")).read_text(encoding="utf8")
        (d/"Probe.java").write_text(PROBE.replace("ADMIT","cityAdmitted" if pipeline else "hasBudget").replace("WINDOW","4" if pipeline else "1"),encoding="utf8")
        subprocess.run(["javac","-encoding","UTF-8","--release","17","-d",path,*map(str,d.rglob("*.java"))],check=True)
        print(rev or "current",subprocess.check_output(["java","-cp",path,"com.yourname.radaraddon.campaign.Probe"],text=True,timeout=20))
