"""Run unchanged CrewRadar service and vehicleFrame with explicit MC/VS/RF boundary doubles.
The RF fixture uses production SensorMath for beam admission. It does NOT run the RF kernel,
world ingest, real antenna motors, Forge lifecycle, renderer or actual missile guidance.
NBT UUID conversion is an explicit boundary double because real NbtUtils also verifies world BlockState types;
CrewRadarTest separately executes the real CompoundTag/NbtUtils and all actual packet codecs.
"""
from pathlib import Path
import subprocess,tempfile,os

ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'src/main/java'
P='com/yourname/radaraddon/'
S={}
def stub(path,body):
    pkg=path.rsplit('/',1)[0].replace('/','.')
    S[path+'.java']='package '+pkg+';\n'+body
def method(text,signature):
    start=text.index(signature);pos=text.index('{',start)+1;depth=1
    while depth:
        depth+=(text[pos]=='{')-(text[pos]=='}');pos+=1
    return text[start:pos]

stub('net/minecraft/world/level/block/state/BlockState','public class BlockState {public Object block;public Object getBlock(){return block;}}')
stub('net/minecraft/world/entity/Entity','public class Entity {private final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}}')
stub('net/minecraft/nbt/NbtUtils','''public class NbtUtils {
 public static IntArrayTag createUUID(java.util.UUID id){long a=id.getMostSignificantBits(),b=id.getLeastSignificantBits();return new IntArrayTag(new int[]{(int)(a>>32),(int)a,(int)(b>>32),(int)b});}
 public static java.util.UUID loadUUID(Tag tag){int[] a=((IntArrayTag)tag).getAsIntArray();return new java.util.UUID(((long)a[0]<<32)|(a[1]&0xffffffffL),((long)a[2]<<32)|(a[3]&0xffffffffL));}
}''')
stub('net/minecraft/server/level/ServerLevel','''public class ServerLevel {
 public long tick=100,ship=101;public boolean live=true,loaded=true,campaign,blocked,flooded,jammed,air=true;
 public net.minecraft.world.level.block.state.BlockState state=new net.minecraft.world.level.block.state.BlockState();
 public java.util.List<com.yourname.radaraddon.turret.TurretRingBlockEntity> rings=new java.util.ArrayList<>();
 public long getGameTime(){return tick;}public boolean hasChunkAt(Object p){return loaded;}
 public net.minecraft.world.level.block.state.BlockState getBlockState(Object p){return state;}
}''')
stub('net/minecraft/server/level/ServerPlayer','''public class ServerPlayer extends net.minecraft.world.entity.Entity {
 public final java.util.UUID uuid=java.util.UUID.randomUUID();public ServerLevel level;public boolean alive=true,spectator;
 public Object vehicle;public ServerLevel serverLevel(){return level;}public boolean isAlive(){return alive;}
 public boolean isSpectator(){return spectator;}public Object getVehicle(){return vehicle;}
 public java.util.UUID getUUID(){return uuid;}public void displayClientMessage(Object text,boolean action){}
}''')
stub(P+'crew/CrewSeatEntity','''public class CrewSeatEntity {
 public int role=1;public net.minecraft.core.BlockPos pos=net.minecraft.core.BlockPos.ZERO;
 public int seatRole(){return role;}public net.minecraft.core.BlockPos seatPos(){return pos;}
}''')
stub(P+'crew/CrewSeatBlock','public class CrewSeatBlock {public int role=1;public int role(){return role;}}')
stub(P+'crew/CrewSeatAssign','public class CrewSeatAssign {public static final int ROLE_GUNNER=1,ROLE_COMMANDER=2,ROLE_OTHER=3;}')
stub(P+'crew/backend/CrewCampaignUnits','public class CrewCampaignUnits {public static boolean campaignUnit(net.minecraft.server.level.ServerLevel l,long ship){return l.campaign;}}')
stub(P+'vs2/VsPhysics','''public class VsPhysics {
 public static boolean isLiveLevel(net.minecraft.server.level.ServerLevel l){return l!=null&&l.live;}
 public static Object shipAt(net.minecraft.server.level.ServerLevel l,Object pos){return l.ship==0?null:l.ship;}
 public static long shipId(Object ship){return ship==null?0:((Number)ship).longValue();}
}''')
stub(P+'turret/TurretRingBlockEntity','''public class TurretRingBlockEntity {
 public boolean automatic=true;public java.util.List<Object> bearings=new java.util.ArrayList<>();public boolean crewAutomatic(){return automatic;}
}''')
stub(P+'turret/TurretGunPort','public class TurretGunPort {public static java.util.List<TurretRingBlockEntity> all(net.minecraft.server.level.ServerLevel l,Object ship){return l.rings;}}')
stub(P+'turret/TurretBearings','public class TurretBearings {public static java.util.List<Object> bearings(TurretRingBlockEntity ring){return ring.bearings;}}')
stub(P+'block/entity/RadarAntennaBlockEntity','''public class RadarAntennaBlockEntity {
 public static final int PRI_TRACK_STARE=50,PRI_SEARCH_SCAN=20;
 public net.minecraft.core.BlockPos pos=net.minecraft.core.BlockPos.ZERO;public boolean on=true,feed=true,operational=true,removed;
 public long switched=-999;public int spin,stare,ended;public float heading,command,localOffset=30;
 public java.util.List<net.minecraft.core.BlockPos> consoles=new java.util.ArrayList<>();
 public net.minecraft.core.BlockPos getBlockPos(){return pos;}public boolean isRemoved(){return removed;}
 public boolean crewRadarOn(){return on;}public long crewSwitchAt(){return switched;}public void setCrewRadarOn(boolean v){on=v;}
 public boolean crewOperational(){return operational;}public boolean hasFeed(){return feed;}
 public java.util.List<net.minecraft.core.BlockPos> linkConsoles(){return consoles;}
 public void endStare(){ended++;}public void commandSpin(int priority,Object from){spin++;}
 public void commandStare(int priority,float heading,Object from){stare++;command=heading;}
 public net.minecraft.world.phys.Vec3 feedWorldPos(){return new net.minecraft.world.phys.Vec3(0,70,0);}
 public float headingToward(net.minecraft.world.phys.Vec3 target){var delta=target.subtract(feedWorldPos());return (float)Math.toDegrees(Math.atan2(delta.z,delta.x))+localOffset;}
 public String effectiveCallsign(){return "Test dish "+pos;}
}''')
stub(P+'radar/ScanContext','''public class ScanContext {
 public net.minecraft.server.level.ServerLevel level;public net.minecraft.world.phys.Vec3 origin,beamDir;
 public double headingDeg,maxRange;public long ownShipId;public float physicalHalfDeg=4,previous;
 public boolean physicalAntenna=true,feedOk=true;public boolean searchFlooded(){return level.flooded;}
 public static ScanContext forEcs(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos seat,com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity ant,int range,float prev){
  var c=new ScanContext();c.level=l;c.origin=ant.feedWorldPos();c.beamDir=new net.minecraft.world.phys.Vec3(1,0,0);c.headingDeg=ant.heading;c.maxRange=1200;c.ownShipId=l.ship;c.previous=prev;return c;
 }
}''')
stub(P+'radar/SensorPlatform','''public class SensorPlatform {
 public static void ingest(net.minecraft.server.level.ServerLevel l,Object origin,double range){com.yourname.radaraddon.sensor.SensorCore.level=l;}
}''')
stub(P+'radar/SensorIlluminateIndex','''public class SensorIlluminateIndex {
 public static int pulses;public static void publish(Object level,Object pulse){pulses++;}
}''')
stub(P+'campaign/CampaignIntel','public class CampaignIntel {public static void observe(Object level,Object origin,long own,Object frame){}}')
stub(P+'radar/AirTargetCheck','public class AirTargetCheck {public static boolean isAir(net.minecraft.server.level.ServerLevel l,long id){return l.air;}}')
stub(P+'ScanExposureRegistry','public class ScanExposureRegistry {public static int exposures;public static void register(Object l,long id,Object pos){exposures++;}}')
stub(P+'guidance/RadiatingEmitterIndex','''public class RadiatingEmitterIndex {
 public static final java.util.Map<net.minecraft.core.BlockPos,RadiatingEmitterKind> sources=new java.util.HashMap<>();
 public static void upsert(Object l,net.minecraft.core.BlockPos pos,long ship,RadiatingEmitterKind kind,boolean on,Object rf){sources.put(pos,kind);}
 public static void remove(Object l,net.minecraft.core.BlockPos pos){sources.remove(pos);}
}''')
stub(P+'guidance/EmitterWatch','public class EmitterWatch {public static void invalidate(Object level,Object pos){}}')
stub(P+'sensor/RadarJamRules','public class RadarJamRules {public static boolean suppressed(RadarJamVerdict ignored){return SensorCore.level.jammed;}}')
stub(P+'sensor/SensorCore','''public class SensorCore {
 public static boolean enabled=true;public static net.minecraft.server.level.ServerLevel level;public static RadarQuery last;
 public static boolean enabled(){return enabled;}
 public static RadarFrame query(RadarQuery q){
  last=q;if(level.blocked||!SensorMath.inDwell(0,q)||q.focusId!=0&&q.focusId!=202)return RadarFrame.empty();
  var span=new RadarSpan(202,0,1,990,1010,1,1,1000,70,0,0,0,0,10,10,10,1000,"measured fixture",false,true,false,1);
  return new RadarFrame(java.util.List.of(span),java.util.List.of(),null,java.util.List.of(new IlluminatePulse(202,q.ownId,q.mode==RadarQueryMode.STT?IlluminateKind.SARH:IlluminateKind.SEARCH,q.headingDeg,1,level.tick)));
 }
}''')
scan=(SRC/(P+'radar/SensorScanOps.java')).read_text(encoding='utf-8')
stub(P+'radar/SensorScanOps','''import com.yourname.radaraddon.sensor.*;import net.minecraft.server.level.ServerLevel;
 public class SensorScanOps {
 public static RadarQuery queryFrom(ScanContext c,ServerLevel l,RadarQueryMode mode){var q=new RadarQuery();q.mode=mode;q.ownId=c.ownShipId;q.headingDeg=c.headingDeg;q.prevHeadingDeg=c.previous;q.halfAzDeg=6;q.maxRange=c.maxRange;q.dwellPaint=mode==RadarQueryMode.RWS;return q;}
 private static SensorBody[] overlays(Object l,Object c,Object o,double r){return new SensorBody[0];}
 '''+method(scan,'public static RadarFrame vehicleFrame(')+'\n}')
stub(P+'crew/CrewNetwork','''public class CrewNetwork {
 public static final ProbeChannel CHANNEL=new ProbeChannel();
}''')
stub(P+'crew/ProbeChannel','''public class ProbeChannel {
 public final java.util.Map<java.util.UUID,CrewRadarFramePacket> sent=new java.util.HashMap<>();
 public void send(Object target,Object packet){sent.put(((net.minecraft.server.level.ServerPlayer)target).getUUID(),(CrewRadarFramePacket)packet);}
}''')
stub('net/minecraftforge/network/PacketDistributor','''public class PacketDistributor {
 public static final PacketDistributor PLAYER=new PacketDistributor();public Object with(java.util.function.Supplier<?> supplier){return supplier.get();}
}''')
HARNESS='''package com.yourname.radaraddon.crew;
import net.minecraft.server.level.*;import net.minecraft.core.BlockPos;import java.util.*;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.turret.*;import com.yourname.radaraddon.sensor.*;import com.yourname.radaraddon.fleet.FleetRound;
public class RadarServiceProbe {
 static int checks;static ServerLevel l;static ServerPlayer p;static RadarAntennaBlockEntity ant;static TurretRingBlockEntity ring;
 static void ok(boolean v,String why){checks++;if(!v)throw new AssertionError(why);}
 static CrewRadarFramePacket frame(){return CrewNetwork.CHANNEL.sent.get(p.uuid);}
 static void tick(){l.tick++;CrewRadar.tick(l,l.ship,List.of(new CrewGunCand(p,l,l.ship,BlockPos.ZERO,1,0)));}
 static void advance(int n){for(int i=0;i<n;i++)tick();}
 static void fresh(){CrewRadar.clear();SensorCore.enabled=true;l=new ServerLevel();p=new ServerPlayer();p.level=l;p.vehicle=new CrewSeatEntity();l.state.block=new CrewSeatBlock();ant=new RadarAntennaBlockEntity();ring=new TurretRingBlockEntity();ring.bearings.add(ant);l.rings.add(ring);advance(5);}
 static void action(int a,long target){var f=frame();CrewRadar.action(p,new CrewRadarActionPacket(l.ship,f.epoch(),f.revision(),a,target,0));}
 static void lock(){action(1,202);advance(2);action(3,0);advance(24);ok(CrewRadar.locked(l,l.ship)!=null,"actual service settles sampled STT");}
 public static void main(String[] args){
  fresh();ok(frame().total()==1&&frame().state()==4,"physical search fixture produces one measured row");
  ok(com.yourname.radaraddon.guidance.RadiatingEmitterIndex.sources.get(ant.pos)==com.yourname.radaraddon.guidance.RadiatingEmitterKind.SEARCH,"searching physical dish is visible to original ARM emitter index");
  ok(SensorCore.last.mode==RadarQueryMode.RWS&&SensorCore.last.dwellPaint&&SensorCore.last.maxRange==1200,"unchanged bridge preserves physical search query");
  action(1,999);ok(frame().selected()==0,"unknown target number is refused");advance(2);
  var f=frame();CrewRadar.action(p,new CrewRadarActionPacket(l.ship,f.epoch()-1,f.revision(),1,202,0));ok(frame().selected()==0,"old antenna epoch refused");advance(2);
  f=frame();CrewRadar.action(p,new CrewRadarActionPacket(l.ship,f.epoch(),f.revision()-1,1,202,0));ok(frame().selected()==0,"old shared revision refused");advance(2);
  var before=frame();CrewRadar.action(p,new CrewRadarActionPacket(999,0,0,1,202,0));ok(frame()==before,"foreign vehicle refused");
  p.spectator=true;action(1,202);ok(frame().selected()==0,"spectator refused");p.spectator=false;
  p.alive=false;action(1,202);ok(frame().selected()==0,"dead player refused");p.alive=true;
  ((CrewSeatEntity)p.vehicle).role=3;action(1,202);ok(frame().selected()==0,"driver role refused");((CrewSeatEntity)p.vehicle).role=1;
  ((CrewSeatBlock)l.state.block).role=3;action(1,202);ok(frame().selected()==0,"stale seat entity cannot retain gunner role after block change");((CrewSeatBlock)l.state.block).role=1;
  var original=l;p.level=new ServerLevel();action(1,202);ok(frame().selected()==0,"same ship number in a different world refused");p.level=original;
  lock();ok(SensorCore.last.focusId==202&&SensorCore.last.mode==RadarQueryMode.STT&&!SensorCore.last.dwellPaint&&SensorCore.last.halfAzDeg==4,"STT uses actual narrow beam, not target-directed synthetic query");
  ok(ant.stare>0&&ant.command==30,"physical antenna receives its native world-to-built heading conversion");
  ok(com.yourname.radaraddon.guidance.RadiatingEmitterIndex.sources.get(ant.pos)==com.yourname.radaraddon.guidance.RadiatingEmitterKind.TRACKING,"physical STT changes emitter kind");
  var entity=new net.minecraft.world.entity.Entity();ok(CrewRadarLaunch.stamp(l,entity,p,BlockPos.ZERO,FleetRound.ESSM),"current exact native crew projectile receives cue");
  var pending=new net.minecraft.nbt.CompoundTag();pending.put("ForgeData",entity.getPersistentData().copy());
  ok(entity.getPersistentData().getLong("target_ship")==202&&CrewRadarLaunch.valid(l,pending),"serialized lid retains authorized exact target");
  ant.on=false;ok(!CrewRadarLaunch.valid(l,pending),"power loss invalidates accepted lid immediately");ant.on=true;
  ant.feed=false;ok(!CrewRadarLaunch.valid(l,pending),"removed feed invalidates accepted lid immediately");ant.feed=true;
  ring.bearings.clear();ok(!CrewRadarLaunch.valid(l,pending),"detached physical antenna invalidates accepted lid immediately");ring.bearings.add(ant);
  ant.consoles.add(BlockPos.ZERO);ok(!CrewRadarLaunch.valid(l,pending),"manual console takeover invalidates vehicle cue");ant.consoles.clear();
  ant.heading=90;advance(10);ok(CrewRadar.locked(l,l.ship)==null,"requested target cannot move physical query beam ahead of actual servo");ant.heading=0;advance(24);
  l.blocked=true;advance(10);ok(CrewRadar.locked(l,l.ship)==null&&frame().phase()==3,"missing returns coast but cannot authorize fire (including five-tick display cadence)");
  l.blocked=false;advance(4);ok(CrewRadar.locked(l,l.ship)==null,"return after outage must settle anew");advance(20);ok(CrewRadar.locked(l,l.ship)!=null,"reacquired return eventually settles");
  l.jammed=true;advance(5);ok(frame().state()==5&&frame().locked()==0&&!CrewRadarLaunch.valid(l,pending),"jam suppresses lock and old lid");
  ok(com.yourname.radaraddon.guidance.RadiatingEmitterIndex.sources.containsKey(ant.pos),"receiver jam does not make transmitter invisible");
  fresh();lock();var old=frame();var second=new RadarAntennaBlockEntity();second.pos=new BlockPos(5,0,0);ring.bearings.add(second);action(5,0);advance(5);
  ok(frame().epoch()!=old.epoch()&&frame().locked()==0&&ant.ended>0,"antenna switch releases old physical stare and clears tracks");
  fresh();ant.consoles.add(BlockPos.ZERO);int spins=ant.spin;advance(5);ok(frame().state()==2&&ant.spin==spins&&ant.stare==0,"bound original radar console is never commandeered");
  fresh();ant.feed=false;advance(5);ok(frame().state()==3&&frame().total()==0,"feed loss clears picture");
  fresh();l.flooded=true;advance(5);ok(frame().state()==6&&frame().locked()==0,"flooded antenna provides no lock");
  fresh();SensorCore.enabled=false;advance(5);ok(frame().state()==7,"disabled physical core has no all-seeing fallback");
  fresh();lock();CrewRadar.retain(Set.of());ok(CrewRadar.locked(l,l.ship)==null,"last crew exit clears source");
  fresh();lock();CrewRadar.toggle(p,l.ship);ok(!ant.on&&CrewRadar.locked(l,l.ship)==null,"authorized power hotkey clears lock immediately");
  ok(!com.yourname.radaraddon.guidance.RadiatingEmitterIndex.sources.containsKey(ant.pos),"power switch immediately removes own emission");
  fresh();lock();l.live=false;ok(CrewRadar.locked(l,l.ship)==null,"FakeLevel has no launch authority");l.live=true;
  CrewRadar.forget(l.ship);ok(CrewRadar.locked(l,l.ship)==null,"ship deletion clears source");
  ok(com.yourname.radaraddon.guidance.RadiatingEmitterIndex.sources.isEmpty(),"forget/clear do not leak ghost emitters");
  System.out.println("PASS "+checks+" unchanged service/bridge/launch checks with explicit MC/VS/RF doubles; game NOT RUN");
 }
}'''

def main():
    cp_path=Path(os.environ.get('CREW_PROJECT_CLASSPATH','C:/Users/3k9s/.codex/build-cache/radar-import-1201/racks-classpath.txt'))
    cp=cp_path.read_text(encoding='utf-8').strip()
    names=['CrewRadar','CrewRadarSession','CrewRadarContact','CrewRadarMemory','CrewRadarOption','CrewRadarActionPacket','CrewRadarFramePacket','CrewRadarLaunch','CrewGunCand']
    with tempfile.TemporaryDirectory(prefix='crew-radar-service-') as tmp:
        sources=[SRC/(P+'crew/'+name+'.java') for name in names]
        for path,body in {**S,P+'crew/RadarServiceProbe.java':HARNESS}.items():
            file=Path(tmp)/path;file.parent.mkdir(parents=True,exist_ok=True);file.write_text(body,encoding='utf-8');sources.append(file)
        built=subprocess.run(['javac','-encoding','UTF-8','-cp',cp,'-d',tmp,*map(str,sources)])
        if built.returncode: raise SystemExit(built.returncode)
        tested=subprocess.run(['java','-cp',tmp+os.pathsep+cp,'com.yourname.radaraddon.crew.RadarServiceProbe'])
        if tested.returncode: raise SystemExit(tested.returncode)
        original=(SRC/(P+'crew/CrewRadar.java')).read_text(encoding='utf-8')
        mutants={
            'old_antenna_epoch':original.replace('packet.epoch()==s.epoch && packet.revision()==s.memory.revision()','packet.revision()==s.memory.revision()'),
            'steal_bound_antenna':original.replace(' && ant.linkConsoles().isEmpty()',''),
            'world_heading_sent_to_local_servo':original.replace('ant.headingToward(track.predict(now))','(float)Math.toDegrees(Math.atan2(track.predict(now).z-ant.feedWorldPos().z,track.predict(now).x-ant.feedWorldPos().x))'),
        }
        mutant_file=Path(tmp)/(P+'crew/CrewRadar.java');mutant_file.parent.mkdir(parents=True,exist_ok=True)
        for name,text in mutants.items():
            assert text!=original,name
            mutant_file.write_text(text,encoding='utf-8')
            built=subprocess.run(['javac','-encoding','UTF-8','-cp',tmp+os.pathsep+cp,'-d',tmp,str(mutant_file)],capture_output=True,text=True,encoding='utf-8')
            if built.returncode: print(built.stderr);raise SystemExit(built.returncode)
            rejected=subprocess.run(['java','-cp',tmp+os.pathsep+cp,'com.yourname.radaraddon.crew.RadarServiceProbe'],capture_output=True,text=True,encoding='utf-8')
            assert rejected.returncode!=0 and 'AssertionError' in rejected.stderr,(name,rejected.stdout,rejected.stderr)
            print('REJECTED mutant '+name)

if __name__=='__main__':main()
