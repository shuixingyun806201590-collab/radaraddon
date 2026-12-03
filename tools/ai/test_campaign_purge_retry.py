"""Run actual campaign purge + bridge method bodies with observable VS failures and pool ownership.
No native VS physics/FPS claim. --baseline must expose the abandoned-body regression.
"""
from pathlib import Path
import subprocess,tempfile,shutil,argparse
ROOT=Path(__file__).resolve().parents[2];J=ROOT/'src/main/java/com/yourname/radaraddon'
FILES={
'net/minecraft/server/MinecraftServer.java':'package net.minecraft.server;public class MinecraftServer{}',
'net/minecraft/server/level/ServerLevel.java':'package net.minecraft.server.level;public class ServerLevel{public net.minecraft.server.MinecraftServer getServer(){return new net.minecraft.server.MinecraftServer();}}',
'net/minecraft/world/level/saveddata/SavedData.java':'package net.minecraft.world.level.saveddata;public class SavedData{public boolean dirty;public void setDirty(){dirty=true;}}',
'com/yourname/radaraddon/RadarAddonMod.java':'package com.yourname.radaraddon;public class RadarAddonMod{public static final Log LOGGER=new Log();public static class Log{public void info(String s,Object...a){}public void debug(String s,Object...a){}public void warn(String s,Object...a){}}}',
'com/yourname/radaraddon/combat/ShipLostReason.java':'package com.yourname.radaraddon.combat;public enum ShipLostReason{DISCARDED}',
'com/yourname/radaraddon/debug/DebugProbe.java':'package com.yourname.radaraddon.debug;public class DebugProbe{public static final boolean ON=false;}',
'com/yourname/radaraddon/ai/AiInfoName.java':'package com.yourname.radaraddon.ai;public class AiInfoName{public static String of(Object s){return "fixture";}}',
'com/yourname/radaraddon/blueprint/BlueprintIO.java':'package com.yourname.radaraddon.blueprint;public class BlueprintIO{public static boolean aboard;public static boolean hasPlayerOnShip(net.minecraft.server.level.ServerLevel l,Object s){return aboard;}}',
'com/yourname/radaraddon/campaign/CampaignUnit.java':'package com.yourname.radaraddon.campaign;public class CampaignUnit{public long shipId;}',
'com/yourname/radaraddon/campaign/CampaignSavedData.java':'package com.yourname.radaraddon.campaign;public class CampaignSavedData{public long clock;public java.util.Map<Long,CampaignUnit> units=new java.util.HashMap<>();}',
'com/yourname/radaraddon/vs2/VsPhysics.java':'''package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel;import net.minecraft.server.MinecraftServer;import com.yourname.radaraddon.combat.ShipLostReason;
public class VsPhysics{public static Object hull=new Object();public static boolean exists=true,missingCache,unknown;public static int mode,calls;
public static Object shipById(ServerLevel l,long id){return exists&&!missingCache?hull:null;}
public static boolean deleteShipConfirmed(ServerLevel l,Object s,ShipLostReason r){calls++;if(mode==1||mode==3||mode==5)exists=false;if(mode==4||mode==5)throw new IllegalStateException("delete fixture");return mode==1||mode==2;}
public static ShipPresence shipPresence(MinecraftServer s,long id){return unknown?ShipPresence.UNKNOWN:exists?ShipPresence.PRESENT:ShipPresence.ABSENT;}}
''',
'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java':'package com.yourname.radaraddon.vs2;public class VS2ReflectionHelper{public static Object getShipById(net.minecraft.server.level.ServerLevel l,long id){return VsPhysics.shipById(l,id);}}',
'com/yourname/radaraddon/vs2/VS2ShipOps.java':'package com.yourname.radaraddon.vs2;public class VS2ShipOps{public static boolean deleteShip(net.minecraft.server.level.ServerLevel l,Object s,com.yourname.radaraddon.combat.ShipLostReason r){return VsPhysics.deleteShipConfirmed(l,s,r);}}',
'com/yourname/radaraddon/arena/MockPool.java':'''package com.yourname.radaraddon.arena;public class MockPool extends net.minecraft.world.level.saveddata.SavedData{
public java.util.Map<Long,Object> persistent=new java.util.HashMap<>();public java.util.Set<Long> availableAI=new java.util.HashSet<>();public int unmarks;public boolean failUnmark;
public void unMarkAI(long id){unmarks++;if(failUnmark)throw new IllegalStateException("unmark fixture");}}
''',
}
BRIDGE='''package com.yourname.radaraddon.arena;import java.util.*;import java.lang.reflect.*;import net.minecraft.server.level.ServerLevel;import com.yourname.radaraddon.vs2.*;import com.yourname.radaraddon.combat.ShipLostReason;import com.yourname.radaraddon.RadarAddonMod;
public class TaovAiBridge{public static MockPool POOL;public static boolean present=true;public static Field managerField,persistentField,availableField;public static Method unMarkAI;static void ensure(){}
public static void reset()throws Exception{POOL=new MockPool();POOL.persistent.put(7L,new Object());POOL.availableAI.add(7L);managerField=TaovAiBridge.class.getField("POOL");persistentField=MockPool.class.getField("persistent");availableField=MockPool.class.getField("availableAI");unMarkAI=MockPool.class.getMethod("unMarkAI",long.class);}
public static Set<Long> availableNow(){return new HashSet<>(POOL.availableAI);}
'''
BODIES='''package com.yourname.radaraddon.campaign;import java.util.*;import net.minecraft.server.level.ServerLevel;import com.yourname.radaraddon.vs2.VsPhysics;
public class CampaignBodies{static final Map<Long,Long> PURGE=new java.util.concurrent.ConcurrentHashMap<>();static final Set<Long> POOLED=new HashSet<>(),TEARDOWN=new HashSet<>();
'''
MAIN='''package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.arena.*;import com.yourname.radaraddon.vs2.*;import com.yourname.radaraddon.blueprint.BlueprintIO;import net.minecraft.server.level.ServerLevel;
public class PurgeProbe{static int checks;static ServerLevel l=new ServerLevel();static CampaignSavedData d;
static void ck(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
static void reset()throws Exception{TaovAiBridge.reset();VsPhysics.exists=true;VsPhysics.missingCache=VsPhysics.unknown=false;VsPhysics.mode=VsPhysics.calls=0;BlueprintIO.aboard=false;d=new CampaignSavedData();d.clock=20;CampaignBodies.PURGE.clear();CampaignBodies.POOLED.clear();CampaignBodies.TEARDOWN.clear();CampaignBodies.PURGE.put(7L,0L);CampaignBodies.POOLED.add(7L);}
static void run(){CampaignBodies.purgePooled(l,d);}
static void retained(){ck(CampaignBodies.PURGE.containsKey(7L)&&TaovAiBridge.POOL.availableAI.contains(7L)&&TaovAiBridge.POOL.persistent.containsKey(7L),"failed deletion must retain queue and pool identity");ck(CampaignBodies.PURGE.get(7L)==0,"retry must not extend queue lifetime");ck(CampaignBodies.POOLED.contains(7L)&&CampaignBodies.TEARDOWN.isEmpty(),"failed deletion retains parked flag and clears teardown scope");}
static void gone(){ck(!VsPhysics.exists&&CampaignBodies.PURGE.isEmpty()&&CampaignBodies.POOLED.isEmpty(),"successful deletion retires queue and parked flag");ck(TaovAiBridge.POOL.availableAI.isEmpty()&&TaovAiBridge.POOL.persistent.isEmpty()&&TaovAiBridge.POOL.dirty,"confirmed deletion removes and persists pool bookkeeping");ck(CampaignBodies.TEARDOWN.isEmpty(),"teardown always cleared");ck(TaovAiBridge.POOL.unmarks==0,"confirmed absent hull must not call TAOV live-ship unmark");}
public static void main(String[] args)throws Exception{
reset();run();retained();ck(VsPhysics.calls==1&&TaovAiBridge.POOL.unmarks==0,"failed physical delete cannot unmark AI");d.clock=40;VsPhysics.mode=1;run();gone();ck(VsPhysics.calls==2,"later tick retries physical deletion");
reset();run();CampaignUnit u=new CampaignUnit();u.shipId=7;d.units.put(1L,u);d.clock=40;VsPhysics.mode=1;run();ck(VsPhysics.exists&&VsPhysics.calls==1&&CampaignBodies.PURGE.isEmpty(),"new campaign owner cancels retry");
reset();run();TaovAiBridge.POOL.availableAI.remove(7L);d.clock=40;VsPhysics.mode=1;run();ck(VsPhysics.exists&&VsPhysics.calls==1&&CampaignBodies.PURGE.isEmpty(),"wild AI reuse cancels retry");
reset();run();BlueprintIO.aboard=true;d.clock=40;VsPhysics.mode=1;run();retained();ck(VsPhysics.calls==1,"player boarding defers retry");BlueprintIO.aboard=false;d.clock=60;run();gone();
reset();run();d.clock=CampaignPoolPurge.GIVE_UP+1;run();ck(VsPhysics.calls==1&&CampaignBodies.PURGE.isEmpty()&&VsPhysics.exists,"retry retains original expiry");
reset();VsPhysics.mode=2;run();retained();ck(VsPhysics.calls==1,"successful API return with hull still present is not deletion");
reset();VsPhysics.mode=3;run();gone();
reset();VsPhysics.mode=4;run();retained();d.clock=40;VsPhysics.mode=1;run();gone();
reset();VsPhysics.mode=5;run();gone();
reset();VsPhysics.mode=1;VsPhysics.unknown=true;run();retained();ck(!VsPhysics.exists,"unknown acknowledgment fixture really removed hull");VsPhysics.unknown=false;d.clock=40;run();gone();ck(VsPhysics.calls==1,"record-only retry does not re-delete absent hull");
reset();VsPhysics.missingCache=true;run();retained();ck(VsPhysics.calls==0&&VsPhysics.exists,"missing cache cannot prove absence or authorize deletion");VsPhysics.missingCache=false;VsPhysics.mode=1;d.clock=40;run();gone();
reset();VsPhysics.exists=false;run();gone();ck(VsPhysics.calls==0,"already absent hull only cleans stale pool records");
reset();TaovAiBridge.persistentField=null;run();retained();ck(VsPhysics.calls==0,"broken metadata access cannot start physical deletion");
reset();ck(!TaovAiBridge.purge(null,7)&&!TaovAiBridge.purge(l,0)&&VsPhysics.calls==0,"invalid requests make no changes");
System.out.println("PASS actual purge bridge and scheduler: "+checks+" checks; native runtime pending");}}
'''
def method(source,start,end):return source[source.index(start):source.index(end,source.index(start))]
def read(rel,baseline):
 if baseline:return subprocess.check_output(['git','show','c486b387b:src/main/java/com/yourname/radaraddon/'+rel],cwd=ROOT).decode('utf-8')
 return (J/rel).read_text(encoding='utf-8')
def run(baseline):
 entries=dict(FILES);entries['com/yourname/radaraddon/vs2/ShipPresence.java']=(J/'vs2/ShipPresence.java').read_text(encoding='utf-8')
 entries['com/yourname/radaraddon/campaign/CampaignPoolPurge.java']=read('campaign/CampaignPoolPurge.java',baseline)
 entries['com/yourname/radaraddon/arena/TaovAiBridge.java']=BRIDGE+method(read('arena/TaovAiBridge.java',baseline),'    public static boolean purge(ServerLevel sl, long shipId) {','\n    /**')+'}'
 entries['com/yourname/radaraddon/campaign/CampaignBodies.java']=BODIES+method(read('campaign/CampaignBodies.java',baseline),'    static void purgePooled(ServerLevel l,CampaignSavedData d){','    /** TAOV callers')+'}'
 entries['com/yourname/radaraddon/campaign/PurgeProbe.java']=MAIN
 with tempfile.TemporaryDirectory(prefix='ai-purge-retry-') as tmp:
  p=Path(tmp);files=[]
  for name,body in entries.items():
   q=p/name;q.parent.mkdir(parents=True,exist_ok=True);q.write_text(body,encoding='utf-8');files.append(str(q))
  c=subprocess.run([shutil.which('javac'),'--release','17','-encoding','UTF-8','-d',str(p/'out'),*files],capture_output=True,text=True)
  if c.returncode:raise RuntimeError(c.stderr)
  return subprocess.run([shutil.which('java'),'-cp',str(p/'out'),'com.yourname.radaraddon.campaign.PurgeProbe'],capture_output=True,text=True)
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('--baseline',action='store_true');a=p.parse_args();r=run(a.baseline)
 if a.baseline:
  if r.returncode==0 or 'failed deletion must retain queue and pool identity' not in r.stderr:raise RuntimeError('Unexpected baseline result: '+r.stdout+r.stderr)
  print('Baseline reproduced: failed deletion abandons queue and pool identity')
 else:print(r.stdout,end='');print(r.stderr,end='');raise SystemExit(r.returncode)
