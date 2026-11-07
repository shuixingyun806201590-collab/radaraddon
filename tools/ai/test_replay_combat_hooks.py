"""Run production replay contact/lock hooks and journal with small Forge, VS and registry boundaries."""
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java'
PREFIX = 'com.yourname.radaraddon.'
STUBS = {}
def stub(name, body):
    package = name.rpartition('.')[0]
    STUBS[Path(*name.split('.')).with_suffix('.java')] = f'package {package};\n'+body

stub('net.minecraft.core.BlockPos', '''public record BlockPos(int getX,int getY,int getZ){
 public BlockPos immutable(){return this;}public long asLong(){return ((long)getX<<32)^getZ;} }''')
stub('net.minecraft.world.phys.Vec3','''public class Vec3{public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public double distanceToSqr(double xx,double yy,double zz){return (x-xx)*(x-xx)+(y-yy)*(y-yy)+(z-zz)*(z-zz);}
 public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}}''')
stub('net.minecraft.world.phys.BlockHitResult','''public record BlockHitResult(net.minecraft.core.BlockPos getBlockPos){}''')
stub('net.minecraft.server.level.ServerLevel','''public class ServerLevel{public boolean loaded=true,live=true;public int t;
 public ServerLevel getServer(){return this;}public int getTickCount(){return t;}public long getGameTime(){return t;}
 public boolean hasChunkAt(net.minecraft.core.BlockPos at){return loaded;}}''')
stub('net.minecraft.world.entity.Entity','''public class Entity{public final java.util.UUID id=java.util.UUID.randomUUID();
 public boolean munition,ours,decoy,flame;public long launch;public java.util.UUID getUUID(){return id;}}''')
stub('net.minecraft.world.entity.projectile.Projectile','public class Projectile extends net.minecraft.world.entity.Entity {}')
stub('net.minecraftforge.event.TickEvent','''public class TickEvent{public enum Phase{START,END}
 public static class LevelTickEvent{public Phase phase=Phase.START;public Object level;public LevelTickEvent(Object l){level=l;}}}''')
stub('net.minecraftforge.event.level.LevelEvent','''public class LevelEvent{public static class Unload{public Object getLevel(){return null;}}}''')
stub('net.minecraftforge.event.server.ServerStoppedEvent','public class ServerStoppedEvent{}')
stub('net.minecraftforge.eventbus.api.SubscribeEvent','public @interface SubscribeEvent {}')
stub('net.minecraftforge.fml.common.Mod','public @interface Mod {public @interface EventBusSubscriber{String modid();}}')
stub(PREFIX+'combat.ShipDamageEvents','''public class ShipDamageEvents{public static long launchShipOf(net.minecraft.world.entity.Entity e){return e==null?0:e.launch;}}''')
stub('net.minecraft.world.level.block.entity.BlockEntity','public class BlockEntity{}')
stub(PREFIX+'world.ExistingBlockEntities','''import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.entity.BlockEntity;
 public class ExistingBlockEntities{public static final java.util.Map<BlockPos,BlockEntity> devices=new java.util.HashMap<>();
 public static BlockEntity get(Object l,BlockPos p){return devices.get(p);}}''')
stub(PREFIX+'block.entity.TrackingRadarBlockEntity','''import net.minecraft.world.level.block.entity.BlockEntity;public class TrackingRadarBlockEntity extends BlockEntity{
 public boolean settled;public long locked;public boolean isPowered(){return true;}public static BlockEntity of(BlockEntity b){return b instanceof TrackingRadarBlockEntity?b:null;}
 public boolean isLockSettled(){return settled;}public long getLockedShipId(){return locked;}}''')
stub(PREFIX+'block.entity.AirborneRadarBlockEntity','''import net.minecraft.world.level.block.entity.BlockEntity;public class AirborneRadarBlockEntity extends BlockEntity{
 public java.util.List<Long> radiated=java.util.List.of();public long opticalOnly;public boolean settled=true;public boolean isPowered(){return true;}
 public java.util.List<Long> getRadarLockedShipIds(){return radiated;}
 public boolean hasSettledRadarLock(long t){return settled&&t!=opticalOnly;}}''')
stub(PREFIX+'network.AiLockWarnPacket','public class AiLockWarnPacket{public AiLockWarnPacket(Object...args){}}')
stub(PREFIX+'network.RadarAddonNetwork','public class RadarAddonNetwork{public static void sendToPlayersNear(Object...args){}}')
stub(PREFIX+'radar.SensorIlluminateIndex','public class SensorIlluminateIndex{public static void publish(Object...args){}}')
stub(PREFIX+'sensor.IlluminateKind','public enum IlluminateKind{TRACK}')
stub(PREFIX+'vs2.VS2ReflectionHelper','''import net.minecraft.world.phys.Vec3;public class VS2ReflectionHelper{
 public static boolean isLiveMinecraftLevel(Object l){return true;}public static Object getShipById(Object l,long id){return null;}
 public static Vec3 getShipPos(Object s){return null;}}''')
stub(PREFIX+'BreadMissileVsSafety','''public class BreadMissileVsSafety{public static boolean own;
 public static boolean isMunition(net.minecraft.world.entity.Entity e){return e!=null&&e.munition;}
 public static boolean isDecoyProjectile(net.minecraft.world.entity.Entity e){return e.decoy;}public static boolean isFlameProjectile(net.minecraft.world.entity.Entity e){return e.flame;}
 public static boolean isRadaraddonEntity(net.minecraft.world.entity.Entity e){return e.ours;}
 public static boolean isOwnShipHit(net.minecraft.world.entity.Entity e,Object p){return own;}}''')
stub(PREFIX+'vs2.VsPhysics','''import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.Vec3;
 public class VsPhysics{public static boolean isLiveLevel(ServerLevel l){return l!=null&&l.live;}
 public static boolean isShipyardBlock(ServerLevel l,BlockPos b){return b.getX()>20000000;}
 public static Object shipAt(ServerLevel l,BlockPos b){return b.getX()==28000000?7L:null;}
 public static long shipId(Object ship){return ship==null?0:(Long)ship;}
 public static Vec3 pointToWorld(Object ship,Vec3 p,boolean r){return new Vec3(p.x-28000000,p.y,p.z);}}''')
stub(PREFIX+'vs2.VsShipCache','''import java.util.*;import net.minecraft.world.phys.Vec3;
 public class VsShipCache{public record CachedShip(Vec3 pos){public double dx(){return 1;}public double dy(){return 1;}public double dz(){return 1;}}
 public static Vec3 getRadarWorldPos(Object l,net.minecraft.core.BlockPos pos){return Vec3.atCenterOf(pos);}
 public static Optional<CachedShip> get(Object l,long id){
 return id==33?Optional.empty():Optional.of(new CachedShip(new Vec3(id,1,0)));}}''')
stub(PREFIX+'RadarRegistry','''import java.util.*;import net.minecraft.core.BlockPos;
 public class RadarRegistry{public static final Map<BlockPos,Long> primary=new LinkedHashMap<>();
 public static final Map<BlockPos,Set<Long>> locks=new HashMap<>();public static int queries;
 public static void registerTracking(Object l,BlockPos pos,long id){primary.put(pos,id);locks.put(pos,Set.of(id));}
 public static void unregisterTracking(Object l,BlockPos pos){primary.remove(pos);locks.remove(pos);}
 public static Map<BlockPos,Long> getTrackingRadars(Object l){return primary;}
 public static Set<Long> getLocksAt(Object l,BlockPos p){queries++;return locks.getOrDefault(p,Set.of());}}''')
stub(PREFIX+'observer.record.ReplayRecordServer','public class ReplayRecordServer{public static boolean active=true;public static boolean recording(){return active;}}')
stub(PREFIX+'observer.ObserverServer','public class ObserverServer{public static boolean recordingIn(Object level){return false;}}')

PROBE = '''package com.yourname.radaraddon.observer;
import java.util.*;import com.yourname.radaraddon.RadarRegistry;import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.vs2.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;import net.minecraft.world.phys.*;import net.minecraftforge.event.TickEvent;
public class HooksProbe{
 static int checks;static void ck(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 static ReplayCombatBatch batch(ServerLevel l,long cursor){return ReplayCombatEvents.capture(l,cursor,null,0);}
 static void sweep(ServerLevel l){l.t+=4;ReplayCombatHooks.sample(new TickEvent.LevelTickEvent(l));}
 static void radar(){
  ServerLevel l=new ServerLevel();BlockPos ground=new BlockPos(40,65,80),yard=new BlockPos(28000000,1,1),unknownYard=new BlockPos(28000005,1,1);
  RadarRegistry.primary.put(ground,10L);RadarRegistry.locks.put(ground,new LinkedHashSet<>(List.of(10L,11L,66L)));
  RadarRegistry.primary.put(yard,12L);RadarRegistry.locks.put(yard,Set.of(12L));
  RadarRegistry.primary.put(unknownYard,13L);RadarRegistry.locks.put(unknownYard,Set.of(13L));
  var stations=com.yourname.radaraddon.world.ExistingBlockEntities.devices;
  var air=new com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity();air.opticalOnly=66;stations.put(ground,air);stations.put(yard,air);stations.put(unknownYard,air);
  BlockPos warm=new BlockPos(200,65,200),settling=new BlockPos(120,65,100);
  var tracking=new com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity();tracking.locked=61;stations.put(settling,tracking);
  RadarRegistry.registerTracking(l,settling,61);
  com.yourname.radaraddon.ai.AiLockWarnServer.pulse(l,warm,41,62,null,80,100,true);
  sweep(l);var first=batch(l,0);
  ck(first.locks().size()==3,"ground primary and secondary plus ship sensor; unresolved yard excluded");
  var g=first.locks().stream().filter(e->e.targetShip()==10).findFirst().orElseThrow();
  ck(g.sourceShip()==0&&g.sourceX()==40.5,"ordinary world radar uses its block centre");
  var ship=first.locks().stream().filter(e->e.targetShip()==12).findFirst().orElseThrow();
  ck(ship.sourceShip()==7&&ship.sourceX()==.5,"ship radar reports world coordinates");
  ck(first.changes().stream().noneMatch(e->e.targetShip()==61||e.targetShip()==62||e.targetShip()==66),"real AI warning pulse, EO-only and unsettled FCR rows cannot establish a replay lock");
  tracking.settled=true;sweep(l);
  ck(batch(l,first.cursor()).locks().stream().anyMatch(e->e.targetShip()==61),"settled physical tracking radar confirms its own target");
  ReplayCombatHooks.virtualTrack(l,15,64,new Vec3(3,1,0),new Vec3(20,10,0));
  ck(batch(l,first.cursor()).locks().stream().anyMatch(e->e.sensorKey().equals("acm15")&&e.targetShip()==64),"confirmed ACM held track is distinct from its warning registration");
  air.radiated=List.of(65L);var reported=new com.yourname.radaraddon.block.entity.AirborneRadarTarget(65,new Vec3(100,55,5),null,300,false,false);
  ReplayCombatHooks.wingman(l,UUID.randomUUID(),new Vec3(2,300,8),air,List.of());
  ck(batch(l,first.cursor()).locks().stream().noneMatch(e->e.targetShip()==65),"requested but unobserved wingman target has no lock line");
  ReplayCombatHooks.wingman(l,UUID.randomUUID(),new Vec3(2,300,8),air,List.of(reported));
  ck(batch(l,first.cursor()).locks().stream().anyMatch(e->e.targetShip()==65&&e.sourceY()==300&&e.sourceShip()==0),"wingman's own real RF volume has its actual moving origin");
  RadarRegistry.locks.put(ground,Set.of(11L));sweep(l);var second=batch(l,first.cursor());
  ck(second.changes().stream().anyMatch(e->e.kind()==ReplayCombatEvent.UNLOCK&&e.targetShip()==10),"actual removed secondary unlocks");
  var many=new LinkedHashSet<Long>();for(long i=100;i<10000;i++)many.add(i);
  RadarRegistry.locks.put(yard,many);
  for(int i=0;i<8;i++){
    RadarRegistry.queries=0;sweep(l);var sample=batch(l,second.cursor());
    ck(RadarRegistry.queries<=2*128,"bounded work even if one radar advertises thousands of targets");
    ck(sample.locks().size()<=128&&sample.locks().stream().anyMatch(e->e.targetShip()==11),"existing real lock remains live throughout discovery");
  }
  RadarRegistry.primary.clear();RadarRegistry.locks.clear();ReplayCombatHooks.stopped(null);ReplayCombatEvents.clear();
 }
 static void evidence(){
  ServerLevel l=new ServerLevel();Entity shot=new Entity();shot.munition=true;shot.launch=9;
  Vec3 p=new Vec3(5,6,7);BlockPos cell=new BlockPos(28000000,6,7);UUID request=UUID.randomUUID();
  ReplayCombatHooks.hull(l,shot,new WorldShipRayHit(p,WorldShipRayKind.BLOCK,77,cell));
  ReplayCombatHooks.hull(l,shot,new WorldShipRayHit(p,WorldShipRayKind.MISS,77,cell));
  ReplayCombatHooks.hull(l,shot,new WorldShipRayHit(p,WorldShipRayKind.SHIP,77,null));
  ReplayCombatHooks.blocks(l,request,9,77,1,p);ck(batch(l,0).changes().isEmpty(),"terrain, miss, missing voxel and unbound blast cannot mark HIT");
  ReplayCombatHooks.hull(l,shot,new WorldShipRayHit(p,WorldShipRayKind.SHIP,7,cell));var a=batch(l,0);
  ck(a.changes().size()==1&&a.changes().get(0).munition().equals(shot.id)&&a.changes().get(0).sourceShip()==9,"real hull contact retains round and source");
  ReplayCombatHooks.blast(l,request,shot);ReplayCombatHooks.blocks(l,request,9,8,0,p);
  ck(batch(l,a.cursor()).changes().isEmpty(),"explosion with no applied ship blocks is not a hit");
  ReplayCombatHooks.blocks(l,request,9,7,2,p);ReplayCombatHooks.contact(l,shot,7,p);
  ck(batch(l,a.cursor()).changes().isEmpty(),"positive debit and blocks do not duplicate already confirmed physical contact");
  l.t=24;ReplayCombatHooks.blocks(l,request,9,8,1,p);var b=batch(l,a.cursor());
  ck(b.changes().size()==1&&b.changes().get(0).targetShip()==8&&b.changes().get(0).munition().equals(shot.id),"delayed block damage retains the original round UUID");
  Entity old=new Entity();old.munition=true;BreadMissileVsSafety.own=true;
  ReplayCombatHooks.hull(l,old,new BlockHitResult(cell),new Vec3(28000000,6,7));ck(batch(l,b.cursor()).changes().isEmpty(),"launch hull isn't a legacy hit");
  BreadMissileVsSafety.own=false;ReplayCombatHooks.hull(l,old,new BlockHitResult(cell),new Vec3(28000000,6,7));
  var legacy=batch(l,b.cursor());ck(legacy.changes().size()==1&&legacy.changes().get(0).x()==0,"verified legacy voxel face is transformed to world");
  ReplayCombatHooks.taov(l,21,cell,"TIME_OUT");ReplayCombatHooks.taov(l,21,cell,"OUT_OF_RANGE");ReplayCombatHooks.taov(l,21,cell,"NOT_NO_MASS");
  ck(batch(l,legacy.cursor()).changes().isEmpty(),"cleanup or similar reason cannot manufacture a kill");
  ReplayCombatHooks.taov(l,21,cell,"NO_MASS");ReplayCombatHooks.taov(l,21,cell,"NO_MASS");var kill=batch(l,legacy.cursor());
  ck(kill.changes().size()==1&&kill.changes().get(0).kind()==ReplayCombatEvent.DESTROYED,"actual NO_MASS once per target");
  ReplayCombatHooks.taov(l,33,new BlockPos(28000005,4,9),"NO_MASS");ck(batch(l,kill.cursor()).changes().isEmpty(),"unresolved shipyard coordinate cannot produce distant marker");
  var shell=new net.minecraft.world.entity.projectile.Projectile();shell.ours=true;shell.decoy=true;
  ReplayCombatHooks.contact(l,shell,16,p);ck(batch(l,kill.cursor()).changes().isEmpty(),"a flare is not a weapon receipt");
  shell.decoy=false;ReplayCombatHooks.contact(l,shell,16,p);var cannon=batch(l,kill.cursor());
  ck(cannon.changes().size()==1&&cannon.changes().get(0).munition().equals(shell.getUUID()),"a registered guided shell with a positive receipt retains its UUID");
  com.yourname.radaraddon.observer.record.ReplayRecordServer.active=false;ReplayCombatHooks.taov(l,22,cell,"NO_MASS");
  ck(batch(l,cannon.cursor()).changes().isEmpty(),"inactive recorder does not observe callbacks");
  com.yourname.radaraddon.observer.record.ReplayRecordServer.active=true;l.live=false;ReplayCombatHooks.taov(l,22,cell,"NO_MASS");
  ck(batch(l,cannon.cursor()).changes().isEmpty(),"fake level ignores callbacks while a real server session is recording");
 }
 public static void main(String[] args){radar();evidence();System.out.println("PASS "+checks+" production replay combat hooks/journal; Forge/VS stubbed");}
}
'''

def main():
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix='replay-evidence-') as tmp:
        root = Path(tmp)
        files = []
        for name, text in STUBS.items():
            p = root/name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding='utf-8')
            files.append(p)
        probe = root/'HooksProbe.java'
        probe.write_text(PROBE, encoding='utf-8')
        files.append(probe)
        files.extend(SRC/'com/yourname/radaraddon/observer'/f'{name}.java' for name in (
            'ReplayCombatHooks','ReplayRadarContact','ReplayRadarSweep','ReplayCombatEvents','ReplayCombatEvent','ReplayCombatJournal','ReplayCombatBatch'))
        files.append(SRC/'com/yourname/radaraddon/ai/AiLockWarnServer.java')
        files.append(SRC/'com/yourname/radaraddon/block/entity/AirborneRadarTarget.java')
        files.append(SRC/'com/yourname/radaraddon/vs2/WorldShipRayKind.java')
        # These hooks consume the clip record. The real far-flight suite exercises its production call site.
        hit=root/'WorldShipRayHit.java'
        hit.write_text('package com.yourname.radaraddon.vs2;public record WorldShipRayHit(net.minecraft.world.phys.Vec3 location,WorldShipRayKind kind,long shipId,net.minecraft.core.BlockPos blockPos){}',encoding='utf-8')
        out=root/'classes';out.mkdir()
        subprocess.run([str(javac),'-encoding','UTF-8','-d',str(out),*map(str,files),str(hit)],check=True)
        subprocess.run([str(java),'-cp',str(out),'com.yourname.radaraddon.observer.HooksProbe'],check=True)
if __name__=='__main__':
    main()
