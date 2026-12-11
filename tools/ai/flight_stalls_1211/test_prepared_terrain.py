#!/usr/bin/env python3
"""Small real Provider regression: prepared prefetch ownership and unchanged null-ships collision semantics."""
from pathlib import Path
import sys,tempfile,subprocess
ROOT=Path(__file__).resolve().parents[3]
sys.path.insert(0,str(ROOT/'tools/ai'))
import test_munition_terrain as fixture
SERVICE='''package com.yourname.radaraddon.munition.terrain;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
public class AmmoBaseHeightService {
 public static int calls;public static Vec3 velocity;public static boolean enabled=true;
 public static boolean enabled(){return enabled;}public static int prefetch(ServerLevel l,Vec3 p,Vec3 v){calls++;velocity=v;return 1;}
 public static AmmoHeightSample lookup(ServerLevel l,int x,int z){return null;}public static AmmoHeightSample lookupChunkFree(ServerLevel l,int x,int z){return null;}
 public static boolean offerChunkFree(ServerLevel l,int x,int z){return false;}public static boolean supported(ServerLevel l){return false;}
 public static void discard(ServerLevel l){}public static void discardAll(){}
}'''
JAVA='''import java.util.*;import com.yourname.radaraddon.munition.terrain.*;import com.yourname.radaraddon.vs2.*;import net.minecraft.server.level.*;import net.minecraft.world.level.*;import net.minecraft.world.level.chunk.*;import net.minecraft.world.phys.*;
public class PreparedTerrainCheck {
 static int checks;static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}static void load(ServerLevel l,int x){l.source.chunks.put(ChunkPos.asLong(x,0),new LevelChunk());}
 static void same(TerrainResult a,TerrainResult b){check(a.confidence()==b.confidence()&&a.waitReason()==b.waitReason(),"confidence/wait reason unchanged");check(a.knownEnd().distanceToSqr(b.knownEnd())==0,"known prefix unchanged");check(a.hasHit()==b.hasHit()&&(!a.hasHit()||a.hit().location().distanceToSqr(b.hit().location())==0),"hit unchanged");check(a.requiredChunks().size()==b.requiredChunks().size(),"required size unchanged");for(int i=0;i<a.requiredChunks().size();i++)check(a.requiredChunks().get(i).x==b.requiredChunks().get(i).x&&a.requiredChunks().get(i).z==b.requiredChunks().get(i).z,"required chunk unchanged");check(a.fluidEntry()==b.fluidEntry()&&a.endInFluid()==b.endInFluid(),"null-ships fluid semantics unchanged");}
 public static void main(String[] args){Vec3 from=new Vec3(0,10,0),velocity=new Vec3(20,0,0),to=from.add(velocity);
  for(int mode=0;mode<3;mode++){var l=new ServerLevel();load(l,0);if(mode==0)load(l,1);WorldShipRayClip.forced=mode==2?new Vec3(5,10,0):null;AmmoBaseHeightService.calls=0;
   TerrainResult old=AmmoTerrainProviderBefore.queryFlight(l,from,to,42,true,null);check(AmmoBaseHeightService.calls==1&&AmmoBaseHeightService.velocity.x==1600,"old query derives segment times eighty prefetch");int clips=WorldShipRayClip.calls;
   AmmoBaseHeightService.calls=0;AmmoBaseHeightService.prefetch(l,from,velocity.scale(20));TerrainResult prepared=AmmoTerrainProvider.queryFlightPrepared(l,from,to,42,true,null);check(AmmoBaseHeightService.calls==1&&AmmoBaseHeightService.velocity.x==400,"prepared retains only explicit real per-second prefetch");check(WorldShipRayClip.calls==clips+1&&WorldShipRayClip.munitionCalls==0,"null ships still uses original world/ship clip");same(old,prepared);
   check(mode==1?prepared.confidence()==TerrainConfidence.UNKNOWN:prepared.exact(),"loaded/unknown/known-hit cases actually exercised");
   int calls=AmmoBaseHeightService.calls;TerrainResult exact=AmmoTerrainProvider.queryFlightPrepared(l,from,new Vec3(5,10,0),42,false,null);check(exact.exact()&&AmmoBaseHeightService.calls==calls,"exact event confirmation also does not prefetch");
  }
  WorldShipRayClip.forced=null;var l=new ServerLevel();load(l,0);load(l,1);AmmoBaseHeightService.calls=0;AmmoTerrainProvider.query(l,from,to,42);AmmoTerrainProvider.queryFlight(l,from,to,42,true,null);AmmoTerrainProvider.queryChunkFree(l,from,to,42,true,null);check(AmmoBaseHeightService.calls==3,"all compatibility entrypoints retain their prefetch");
  AmmoTerrainProvider.queryFlightPrepared(l,from,to,42,true,List.of());check(AmmoBaseHeightService.calls==3&&WorldShipRayClip.munitionCalls==1,"explicit ships entry preserves separate clip path without prefetch");
  AmmoBaseHeightService.enabled=false;AmmoTerrainProvider.queryFlight(l,from,to,42,true,null);check(AmmoBaseHeightService.calls==3,"disabled compatibility prefetch stays disabled");
  System.out.println("PASS "+checks+" real Provider prepared/null-ships/prefetch checks; explicit terrain/clip fixtures, no workers or game");
 }
}'''

def main():
    src=ROOT/'src/main/java/com/yourname/radaraddon/munition/terrain'
    campaign=(ROOT/'src/main/java/com/yourname/radaraddon/campaign/CampaignCombat.java').read_text(encoding='utf-8')
    assert campaign.count('AmmoTerrainProvider.queryFlightPrepared(')==3
    assert 'AmmoBaseHeightService.prefetch(l,s.pos,v.scale(20));TerrainResult terrain=AmmoTerrainProvider.queryFlightPrepared' in campaign
    assert campaign.count('BreadMissileVsSafety.launchShipId(e),false,null)')==2
    before=subprocess.run(['git','-C',str(ROOT),'show','75c795b2a:src/main/java/com/yourname/radaraddon/munition/terrain/AmmoTerrainProvider.java'],capture_output=True,text=True,check=True).stdout.replace('AmmoTerrainProvider','AmmoTerrainProviderBefore')
    stubs=dict(fixture.STUBS)
    stubs['com/yourname/radaraddon/munition/terrain/AmmoBaseHeightService.java']=SERVICE
    clip='com/yourname/radaraddon/vs2/WorldShipRayClip.java'
    stubs[clip]=stubs[clip].replace('public static int calls;','public static int calls,munitionCalls;').replace('ships){return new WorldShipRayCheck','ships){munitionCalls++;return new WorldShipRayCheck')
    javac,java=fixture.java_tools()
    with tempfile.TemporaryDirectory(prefix='prepared-terrain-') as td:
        work=Path(td)
        for name,code in stubs.items():
            if name.endswith('Harness.java'):continue
            target=work/name;target.parent.mkdir(parents=True,exist_ok=True);target.write_text(code,encoding='utf-8')
        old=work/'com/yourname/radaraddon/munition/terrain/AmmoTerrainProviderBefore.java';old.parent.mkdir(parents=True,exist_ok=True);old.write_text(before,encoding='utf-8')
        test=work/'PreparedTerrainCheck.java';test.write_text(JAVA,encoding='utf-8')
        names=['AmmoTerrainProvider','TerrainCache','TerrainChunkSnapshot','TerrainResult','TerrainConfidence','TerrainWaitReason','AmmoHeightSample']
        cmd=[javac,'-encoding','UTF-8','-sourcepath',str(work),'-d',str(work/'out'),str(test),str(old),*[str(src/(n+'.java')) for n in names]]
        subprocess.run(cmd,check=True)
        subprocess.run([java,'-Xverify:all','-cp',str(work/'out'),'PreparedTerrainCheck'],check=True)
    print('PASS campaign three call sites retain explicit velocity*20 prefetch and null ships')

if __name__=='__main__':main()
