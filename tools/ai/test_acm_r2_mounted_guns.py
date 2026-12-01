"""Real mounted-gun adapter and unchanged station stock transaction with world boundary fixtures.
The old-code probe compiles the full previous AiNoseGun, against the same no-stock world.
This is executable production-code verification, not an in-game firing test.
"""
from pathlib import Path
import subprocess, tempfile
from test_ds_learning_b2_link import STUBS as BASE, JAVA, SRC, ROOT
from test_acm_r2_fire_gate import method
P='com/yourname/radaraddon/'
S=dict(BASE)
S['net/minecraft/sounds/SoundSource.java']='package net.minecraft.sounds;public enum SoundSource {BLOCKS,PLAYERS}'
S['net/minecraft/world/level/block/entity/BlockEntity.java']='package net.minecraft.world.level.block.entity;public class BlockEntity {public net.minecraft.core.BlockPos getBlockPos(){return net.minecraft.core.BlockPos.ZERO;}}'
def stub(path,body):
 pkg,name=path.rsplit('/',1); S[path+'.java']='package '+pkg.replace('/','.')+'; '+body
stub('net/minecraft/core/BlockPos', 'public record BlockPos(int x,int y,int z){public static final BlockPos ZERO=new BlockPos(0,0,0);public long asLong(){return x;}public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}}')
S['net/minecraft/world/phys/AABB.java']='package net.minecraft.world.phys;public class AABB {public double minX,minY,minZ,maxX=10,maxY=10,maxZ=10;public double getXsize(){return 8;}public double getYsize(){return 8;}public double getZsize(){return 8;}public AABB inflate(double d){return this;}public boolean contains(Vec3 v){return false;}}'
S['net/minecraft/world/phys/Vec3.java']=S['net/minecraft/world/phys/Vec3.java'].replace('public double dot(', 'public double distanceToSqr(Vec3 v){return subtract(v).lengthSqr();}public double dot(')
stub('net/minecraft/server/level/ServerLevel', """public class ServerLevel extends net.minecraft.world.level.Level {
 public long tick=100; public boolean admit=true,live=true,friend=false; public java.util.Random random=new java.util.Random();
 public com.yourname.radaraddon.rcws.RcwsStationBlockEntity station;public java.util.List<ServerPlayer> players=new java.util.ArrayList<>();
 public long getGameTime(){return tick;} public ServerLevel getServer(){return this;} public ServerLevel getPlayerList(){return this;}
 public java.util.List<ServerPlayer> getPlayers(){return players;}public void playSound(Object p,double x,double y,double z,Object s,Object source,float a,float b){}
 public boolean addFreshEntity(net.minecraft.world.entity.Entity e){return admit;}
}""")
stub('net/minecraft/server/level/ServerPlayer', """public class ServerPlayer extends net.minecraft.world.entity.Entity {
 public Object containerMenu;public void displayClientMessage(Object s,boolean b){}public double distanceToSqr(net.minecraft.world.phys.Vec3 p){return 0;}
 public void playNotifySound(Object s,Object source,float a,float b){}
}""")
stub('net/minecraft/network/chat/Component','public class Component {public static Object literal(String s){return s;}}')
stub('javax/annotation/Nullable','public @interface Nullable {}')
stub(P+'vs2/VS2ReflectionHelper',"""public class VS2ReflectionHelper {
 public static Object getShipManagingPos(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l;}
 public static boolean isLiveMinecraftLevel(Object l){return ((net.minecraft.server.level.ServerLevel)l).live;}
 public static long getShipId(Object s){return 7;}public static net.minecraft.server.level.ServerLevel resolveShipyardLevel(Object s,net.minecraft.server.level.ServerLevel l){return l;}
 public static net.minecraft.world.phys.AABB getShipyardAABB(Object s){return new net.minecraft.world.phys.AABB();}
 public static net.minecraft.world.phys.AABB getShipAABB(Object s){return new net.minecraft.world.phys.AABB();}
 public static net.minecraft.world.phys.Vec3 getRawPositionInWorld(Object s){return net.minecraft.world.phys.Vec3.ZERO;}
 public static net.minecraft.world.phys.Vec3 getShipPos(Object s){return net.minecraft.world.phys.Vec3.ZERO;}
 public static net.minecraft.world.phys.Vec3 getShipNose(Object s){return new net.minecraft.world.phys.Vec3(1,0,0);}
 public static net.minecraft.world.phys.Vec3 getShipForward(Object s){return getShipNose(s);}
}""")
stub(P+'world/ExistingBlockEntities',"""public class ExistingBlockEntities {public static void forEachBox(net.minecraft.server.level.ServerLevel l,int a,int b,int c,int d,int e,int f,java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> k){if(l.station!=null)k.accept(l.station);}}""")
stub(P+'vs2/WorldShipRayHit','public record WorldShipRayHit(long shipId) {public net.minecraft.world.phys.Vec3 location(){return null;}}')
stub(P+'vs2/WorldShipRayClip','public class WorldShipRayClip {public static WorldShipRayHit clip(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 f,net.minecraft.world.phys.Vec3 t,long h){return new WorldShipRayHit(l.friend?8:0);}}')
stub(P+'IffRegistry','public class IffRegistry {public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long a,long b){return l.friend;}}')
stub(P+'deadlystrike/DsLaunchContext','public class DsLaunchContext {public static void begin(long t,boolean a,long h){}public static void end(){}}')
stub(P+'deadlystrike/DsTaovGuns', 'public class DsTaovGuns {public static boolean supports(net.minecraft.world.level.block.entity.BlockEntity b){return false;}public static net.minecraft.world.level.block.entity.BlockEntity magazine(net.minecraft.world.level.block.entity.BlockEntity b){return null;}public static int ammunition(net.minecraft.world.level.block.entity.BlockEntity b){return 0;}public static int fire(net.minecraft.world.level.block.entity.BlockEntity b,Object ship,long host,net.minecraft.world.phys.Vec3 aim){return 0;}}')
stub(P+'bench/BenchAcmGate','public class BenchAcmGate {public static boolean hold;public static boolean holdWeapons(long h){return hold;}}')
stub(P+'rcws/RcwsStationMenu','public record RcwsStationMenu(net.minecraft.core.BlockPos pos) {}')
stub(P+'crew/CrewGun','public class CrewGun {public static boolean held;public static boolean crewOwnsMount(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return held;}}')
stub(P+'rcws/RcwsRoundService',"""public class RcwsRoundService {
 public static boolean room=true;public static int emitted;
 public static boolean canAccept(net.minecraft.server.level.ServerLevel l){return room;}
 public static boolean launch(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 f,net.minecraft.world.phys.Vec3 d,boolean mg,boolean prox,long h,java.util.UUID owner,long station){
  if(!l.admit)return false;emitted++;com.yourname.radaraddon.deadlystrike.learn.DsLearnTrace.bind(java.util.UUID.randomUUID(),"rcws", "NONE");return true;}
}""")
# Current heavy stations call the CBC boundary. Its success/failure is controlled by the same admission fixture.
stub(P+'rcws/GunPodCbc',"""public class GunPodCbc {
 public enum Result {FIRED,BLOCKED,UNAVAILABLE}
 public static Result fire(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 f,net.minecraft.world.phys.Vec3 d,int belt,boolean prox,long ship,net.minecraft.server.level.ServerPlayer p){return l.admit?Result.FIRED:Result.UNAVAILABLE;}
 public static net.minecraft.world.phys.Vec3 shipVelPerTick(Object ship,net.minecraft.world.phys.Vec3 p){return net.minecraft.world.phys.Vec3.ZERO;}
}""")
stub(P+'bread/init/MianbaosModernwarfareModSounds',"""public class MianbaosModernwarfareModSounds {
 public static class Sound {public Object get(){return null;}}
 public static final Sound NEW_AUTOCANNON_FIRE=new Sound(),NEW_MACHINEGUN_FIRE=new Sound();
}""")
fire=method((SRC/'rcws/RcwsStationBlockEntity.java').read_text(encoding='utf-8'),'public void fireGun(')
stub(P+'rcws/RcwsStationBlockEntity',"""import net.minecraft.server.level.*;import net.minecraft.world.phys.Vec3;import javax.annotation.Nullable;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;import com.yourname.radaraddon.RadarAddonMod;
public class RcwsStationBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public ServerLevel level;public int gunAmmo;public boolean aligned=true,heavy=true,prox;
 private long nextGun;private int belt;private static final int CANNON_INTERVAL=10,MG_INTERVAL=2;
 public RcwsStationBlockEntity(ServerLevel l,int stock){level=l;gunAmmo=stock;}
 public int gunAmmo(){return gunAmmo;}public boolean heavy(){return heavy;}public net.minecraft.world.level.Level getLevel(){return level;}
 public net.minecraft.core.BlockPos getBlockPos(){return net.minecraft.core.BlockPos.ZERO;}
 public Vec3 worldMuzzle(){return Vec3.ZERO;}public Vec3 worldLook(){return new Vec3(aligned?1:0,aligned?0:1,0);}
 public void aimWorld(ServerLevel l,float yaw,float pitch,boolean slew){}
 private Vec3 stationMuzzle(ServerLevel l){return worldMuzzle();}private Vec3 stationLook(ServerLevel l){return worldLook();}
 private boolean shotLeaves(Vec3 a,Vec3 b){return true;}private long ownShip(ServerLevel l){return 7;}
 private void setChanged(){}private void sync(){}
"""+fire+'}')
H="""
import com.yourname.radaraddon.ai.AiNoseGun;
import com.yourname.radaraddon.deadlystrike.DsMountedGuns;
import com.yourname.radaraddon.rcws.*;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
public class MountedGunProbe {
 static int n;static void ck(boolean b,String m){n++;if(!b)throw new AssertionError(m);}
 public static void main(String[] args){
  ServerLevel l=new ServerLevel();AiNoseGun gun=new AiNoseGun();
  ck(gun.fireCounted(l,l,7,100,0,0,.96)==0,"no physical station must not create CBC ammunition");
  l.station=new RcwsStationBlockEntity(l,2);
  ck(DsMountedGuns.ammunition(l,l)==2,"physical inventory count");
  ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==1&&l.station.gunAmmo==1,"admitted round consumes exactly one physical round");
  ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==0&&l.station.gunAmmo==1,"real station cooldown prevents repeated driver calls");
  l.tick+=10;l.admit=false;
  ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==0&&l.station.gunAmmo==1,"rejected spawn restores real ammunition");
  l.tick+=10;l.admit=true;l.friend=true;
  ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==0&&l.station.gunAmmo==1,"friendly ship on line blocks");
  l.friend=false;l.station.aligned=false;
  ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==0,"unreachable mount angles do not shoot");
  l.station.aligned=true;var player=new ServerPlayer();player.containerMenu=new RcwsStationMenu(net.minecraft.core.BlockPos.ZERO);l.players.add(player);
  ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==0,"manual operator retains station");l.players.clear();
  com.yourname.radaraddon.crew.CrewGun.held=true;
  ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==0&&l.station.gunAmmo==1,"crew-held station is not aimed or fired by ACM");
  com.yourname.radaraddon.crew.CrewGun.held=false;
  ck(DsMountedGuns.fire(l,l,7,new Vec3(GunPodBallistics.RANGE+1,0,0))==0,"cannon range follows actual ballistic spec");
  l.station.heavy=false;ck(DsMountedGuns.fire(l,l,7,new Vec3(81,0,0))==0,"MG does not inherit cannon range");
  l.station.heavy=true;ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==1&&l.station.gunAmmo==0,"last physical round consumed");
  l.tick+=10;ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==0,"empty inventory cannot regenerate");
  l.live=false;ck(DsMountedGuns.ammunition(l,l)==-1,"FakeLevel does not scan");
  System.out.println("PASS "+n+" mounted gun production assertions");
 }
}
"""
def run(old=False):
 files=dict(S)
 files.pop(P+"deadlystrike/DsTaovGuns.java",None)
 files[P+"RadarAddonMod.java"]="package com.yourname.radaraddon;public class RadarAddonMod {public static final Log LOGGER=new Log();public static class Log {public void warn(String s,Object...a){}public void info(String s){}}}"
 for rel in ['deadlystrike/DsMountedGuns.java','deadlystrike/DsPhysicalGunProvider.java','ai/AiNoseGun.java','rcws/RcwsBallistics.java','rcws/GunPodBallistics.java','rcws/RcwsPerf.java']:
  files[P+rel]=(SRC/rel).read_text(encoding='utf-8')
 for p in (SRC/'deadlystrike/learn').glob('*.java'):files[P+'deadlystrike/learn/'+p.name]=p.read_text(encoding='utf-8')
 if old:files[P+'ai/AiNoseGun.java']=subprocess.check_output(['git','show','e7dd2a0e:src/main/java/'+P+'ai/AiNoseGun.java'],cwd=ROOT).decode('utf-8')
 files['MountedGunProbe.java']=H
 with tempfile.TemporaryDirectory(prefix='mounted-gun-') as d:
  paths=[];out=Path(d)
  for name,body in files.items():
   p=out/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');paths.append(str(p))
  c=subprocess.run([str(JAVA/'javac.exe'),'-encoding','UTF-8','-d',d,*paths],capture_output=True,text=True)
  if c.returncode:raise RuntimeError(c.stderr)
  r=subprocess.run([str(JAVA/'java.exe'),'-ea','-cp',d,'MountedGunProbe'],capture_output=True,text=True)
  return r.returncode,r.stdout+r.stderr
if __name__=='__main__':
 code,msg=run();print(msg,end='')
 if code:raise SystemExit(code)
 code,msg=run(True)
 if not code or 'no physical station must not create CBC ammunition' not in msg:raise AssertionError(msg)
 print('EXPECTED OLD-CODE FAILURE: '+msg.splitlines()[0])
