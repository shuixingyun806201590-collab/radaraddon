"""Run the real CampaignBodies.lease body against observable lease fixtures.
Checks only representation admission; does not simulate VS terrain or Minecraft worldgen.
"""
from pathlib import Path
import argparse,subprocess,tempfile,shutil
ROOT=Path(__file__).resolve().parents[2]
REL='src/main/java/com/yourname/radaraddon/campaign/CampaignBodies.java'
STUBS={
'net/minecraft/server/level/ServerLevel.java':'package net.minecraft.server.level; public class ServerLevel {public boolean carried;}',
'net/minecraft/world/phys/Vec3.java':'package net.minecraft.world.phys; public record Vec3(double x,double y,double z){}',
'net/minecraft/core/BlockPos.java':'''package net.minecraft.core;import net.minecraft.world.phys.Vec3;public record BlockPos(int x,int y,int z){public static BlockPos containing(Vec3 p){return new BlockPos((int)Math.floor(p.x()),(int)Math.floor(p.y()),(int)Math.floor(p.z()));}}''',
'net/minecraft/world/level/ChunkPos.java':'''package net.minecraft.world.level;import net.minecraft.core.BlockPos;public class ChunkPos {public int x,z;public ChunkPos(BlockPos p){x=p.x()>>4;z=p.z()>>4;}public long toLong(){return ((long)z<<32)|(x&0xffffffffL);}}''',
'com/yourname/radaraddon/campaign/CampaignUnit.java':'''package com.yourname.radaraddon.campaign;import java.util.UUID;import net.minecraft.world.phys.Vec3;public class CampaignUnit {public UUID id=UUID.randomUUID();public long shipId=7;public CampaignKind kind=CampaignKind.FIGHTER;public String representation="LIVE";public Vec3 pos=new Vec3(-20,200,48);public boolean live(){return representation.equals("LIVE");}}''',
'com/yourname/radaraddon/vs2/VsPhysics.java':'''package com.yourname.radaraddon.vs2;import net.minecraft.server.level.ServerLevel;public class VsPhysics {public static boolean tooFastForChunks(ServerLevel l,long id){return id>0&&l.carried;}}''',
'com/yourname/radaraddon/munition/terrain/LeasePurpose.java':'package com.yourname.radaraddon.munition.terrain;public enum LeasePurpose {REPRESENTATION,COLLISION}',
'com/yourname/radaraddon/munition/terrain/AmmoChunkLeases.java':'''package com.yourname.radaraddon.munition.terrain;import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.ChunkPos;
public class AmmoChunkLeases {public static int requests,radius,released;public static long chunk;public static boolean representation,collision=true;
public static void retain(ServerLevel l,UUID id,LeasePurpose p,Set<Long> chunks){if(p!=LeasePurpose.REPRESENTATION)throw new AssertionError("wrong purpose");}
public static void request(ServerLevel l,UUID id,ChunkPos cp,LeasePurpose p,int r){requests++;radius=r;chunk=cp.toLong();representation=true;}
public static void release(ServerLevel l,UUID id,LeasePurpose p){if(p!=LeasePurpose.REPRESENTATION)throw new AssertionError("weapon lease touched");released++;representation=false;}
public static void release(ServerLevel l,UUID id){collision=false;representation=false;}
public static void reset(){requests=radius=released=0;representation=false;collision=true;}}
''',
}
MAIN=r'''public static void main(String[] args){
 var l=new net.minecraft.server.level.ServerLevel();var u=new CampaignUnit();l.carried=true;
 for(CampaignKind k:new CampaignKind[]{CampaignKind.FIGHTER,CampaignKind.BOMBER,CampaignKind.HELI}){
 u.kind=k;AmmoChunkLeases.reset();AmmoChunkLeases.representation=true;lease(l,u);
 ck(AmmoChunkLeases.requests==0&&!AmmoChunkLeases.representation,"live carried aircraft must release representation instead of loading chunks");
 ck(AmmoChunkLeases.collision,"weapon/collision leases preserved");}
 u.kind=CampaignKind.FIGHTER;u.representation="MATERIALIZING";AmmoChunkLeases.reset();lease(l,u);
 ck(AmmoChunkLeases.requests==1&&AmmoChunkLeases.radius==3,"small spawn lease retained even with stale carried flag");
 ck(AmmoChunkLeases.chunk==(((long)3<<32)|(-2&0xffffffffL)),"negative spawn coordinates unchanged");
 u.representation="LIVE";l.carried=false;AmmoChunkLeases.reset();lease(l,u);ck(AmmoChunkLeases.requests==1,"slow or unsupported physics path retains original lease");
 for(CampaignKind k:CampaignKind.values())if(k!=CampaignKind.FIGHTER&&k!=CampaignKind.BOMBER&&k!=CampaignKind.HELI){
 u.kind=k;l.carried=true;AmmoChunkLeases.reset();lease(l,u);ck(AmmoChunkLeases.requests==1,"non-aircraft lease unchanged");}
 u.kind=CampaignKind.FIGHTER;u.shipId=0;AmmoChunkLeases.reset();lease(l,u);ck(AmmoChunkLeases.requests==1,"no valid ship keeps original preparation");
 u.shipId=7;l.carried=true;AmmoChunkLeases.reset();for(int i=0;i<100;i++)lease(l,u);ck(AmmoChunkLeases.requests==0,"repeated scheduling cannot renew while carried");
 l.carried=false;lease(l,u);ck(AmmoChunkLeases.requests==1,"fallback can resume after carried mode exits");
 System.out.println("PASS actual lease: "+n+" cases; no game FPS/TPS claim");}
 static int n;static void ck(boolean v,String s){n++;if(!v)throw new AssertionError(s);}
'''
def extract(source):
 a=source.index('    private static void lease(ServerLevel l,CampaignUnit u){');end=source.index('{',a);depth=1;i=end+1
 while depth:
  if source[i]=='{':depth+=1
  if source[i]=='}':depth-=1
  i+=1
 return source[a:i]
def run(source):
 with tempfile.TemporaryDirectory(prefix='ai-flight-lease-') as tmp:
  root=Path(tmp);entries=dict(STUBS)
  entries['com/yourname/radaraddon/campaign/CampaignKind.java']=(ROOT/'src/main/java/com/yourname/radaraddon/campaign/CampaignKind.java').read_text(encoding='utf-8')
  entries['com/yourname/radaraddon/campaign/Probe.java']='package com.yourname.radaraddon.campaign;import java.util.Set;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import com.yourname.radaraddon.vs2.VsPhysics;import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;public class Probe{'+extract(source)+MAIN+'}'
  files=[]
  for name,text in entries.items():
   p=root/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8');files.append(str(p))
  result=subprocess.run([shutil.which('javac'),'--release','17','-encoding','UTF-8','-d',str(root/'out'),*files],capture_output=True,text=True)
  if result.returncode:raise RuntimeError(result.stderr)
  return subprocess.run([shutil.which('java'),'-cp',str(root/'out'),'com.yourname.radaraddon.campaign.Probe'],capture_output=True,text=True)
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('--baseline',action='store_true');args=p.parse_args()
 source=(ROOT/REL).read_text(encoding='utf-8')
 if args.baseline:source=subprocess.check_output(['git','show','cf9c5b88b:'+REL],cwd=ROOT).decode('utf-8')
 result=run(source);print(result.stdout+result.stderr,end='')
 if args.baseline:
  assert result.returncode!=0 and 'live carried aircraft' in result.stderr
  print('EXPECTED BASELINE FAILURE: representation lease bypasses fast-flight gate')
 else:
  if result.returncode:raise SystemExit(result.returncode)
  old='if(u.live()&&';assert old in source
  result=run(extract(source).replace(old,'if(true&&',1))
  assert result.returncode!=0 and 'small spawn lease retained' in result.stderr
  print('EXPECTED MUTANT FAILURE: removing live guard breaks spawn preparation')
