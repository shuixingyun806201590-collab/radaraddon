"""Run shipping rack radar scope, cue, memory, classification, adapter and receipt.

Real NBT and native AamKind/IR ownership/release methods. MC worlds, crew authority,
antenna availability, air classification, assignment and Join are explicit boundaries.
The physical radar service has its own regression; neither bench is an in-game flight.
"""
from pathlib import Path
import os, subprocess, tempfile
from test_crew_rack_gps import S as BASE, ROOT, B, CP_FILE, method
from test_crew_radar_service import S as RADAR
from test_crew_fixed_racks import S as FIXED

S=dict(BASE)
S[B+'bread.cannon.FarRocketOps']=FIXED[B+'bread.cannon.FarRocketOps']
S[B+'bread.block.entity.FarrocketslauncherheadBlockEntity']=FIXED[B+'bread.block.entity.FarrocketslauncherheadBlockEntity']
S.pop(B+'crew.CrewRackRadarLaunch',None)
S['net.minecraft.nbt.NbtUtils']=RADAR['net/minecraft/nbt/NbtUtils.java'].split(';',1)[1]
S['net.minecraft.server.level.ServerLevel']=S['net.minecraft.server.level.ServerLevel'].replace('return 500;', 'return tick;').replace('public int updates;', 'public int updates;public long tick=500;public boolean radar=true,powered=true,air=true;')
S['net.minecraft.world.level.Level']=S['net.minecraft.world.level.Level'].replace('public boolean isClientSide()', 'public boolean isClientSide;public boolean isClientSide()')
S[B+'block.entity.RadarAntennaBlockEntity']='''public class RadarAntennaBlockEntity {
 public net.minecraft.core.BlockPos pos=new net.minecraft.core.BlockPos(9,2,7);public net.minecraft.core.BlockPos getBlockPos(){return pos;}}'''
S[B+'crew.CrewRadar']='''public class CrewRadar {
 public static CrewRadarSession session;
 public static boolean equipped(net.minecraft.server.level.ServerLevel l,Object ship){return l.radar;}
 public static CrewRadarSession locked(net.minecraft.server.level.ServerLevel l,long ship){return l.live&&l.radar&&l.powered&&ship==1&&session!=null&&session.level==l&&session.memory.fireContact(l.getGameTime())!=null?session:null;}}'''
S[B+'radar.AirTargetCheck']='''public class AirTargetCheck {
 public static boolean isAir(net.minecraft.server.level.ServerLevel l,long id){return l.air;}
 public static boolean rejects(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,long id){return com.yourname.radaraddon.guidance.aam.AamKind.fromEntity(e)!=com.yourname.radaraddon.guidance.aam.AamKind.VLS_SAM&&!l.air;}}'''
S[B+'fleet.FleetCruisemissileEntity']='''public class FleetCruisemissileEntity extends net.minecraft.world.entity.projectile.Projectile {
 public FleetRound kind=FleetRound.AIM54;public FleetCruisemissileEntity(net.minecraft.server.level.ServerLevel l){super(l);}public FleetRound round(){return kind;}}'''
S[B+'guidance.ir.IrSeekerFlight']='''import net.minecraft.world.entity.Entity;import com.yourname.radaraddon.guidance.aam.AamKind;
 public class IrSeekerFlight {%METHOD%}'''.replace('%METHOD%',method((ROOT/'guidance/ir/IrSeekerFlight.java').read_text(encoding='utf-8'),'public static boolean owns('))
S[B+'guidance.WeaponAssignment']='''public class WeaponAssignment {
 public static int calls;public static net.minecraft.world.entity.Entity last;public static WeaponLockHit hit;
 public static long assign(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,WeaponLockHit h){
 if(l.last!=e)throw new AssertionError("assignment before acceptance");calls++;last=e;hit=h;return h.shipId();}}'''
S[B+'ActiveMissileIndex']='''public class ActiveMissileIndex {
 public static final java.util.Set<java.util.UUID> ids=new java.util.HashSet<>();
 public static void remove(net.minecraft.server.level.ServerLevel l,java.util.UUID id){ids.remove(id);}}'''
S[B+'MissileGuidanceSystem']=S[B+'MissileGuidanceSystem'].replace('public static void releaseToBreadGps', '''public static void register(Entity e,long target){
 if(e.getPersistentData().getLong("target_ship")!=target)throw new AssertionError("wrong native track");TRACK_DATA.put(e.getUUID(),e);}
 public static void releaseToBreadGps''')
for name in ['Farmissile1tansheEntity','Farmissile2tansheEntity','Missile2tansheEntity','Groundmissile3tansheEntity','Groundmissile2tansheEntity','Closemissile1tansheEntity']:
    S[B+'bread.entity.'+name]=f'''public class {name} extends net.minecraft.world.entity.projectile.AbstractArrow {{
 public {name}(net.minecraft.server.level.ServerLevel l){{super(l);}}public {name}(Object type,net.minecraft.server.level.ServerLevel l){{super(l);}}}}'''

TEST='''package com.yourname.radaraddon.crew;
import com.yourname.radaraddon.*;import com.yourname.radaraddon.crew.backend.*;import com.yourname.radaraddon.bread.cannon.*;
import com.yourname.radaraddon.guidance.*;import com.yourname.radaraddon.guidance.aam.*;import com.yourname.radaraddon.eo.*;
import com.yourname.radaraddon.bread.entity.*;import com.yourname.radaraddon.fleet.*;import com.yourname.radaraddon.sensor.RadarSpan;
import net.minecraft.core.*;import net.minecraft.nbt.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.block.entity.*;
public class RackRadarTest {
 static int checks;static void ok(boolean v,String why){checks++;if(!v)throw new AssertionError(why);}
 static ServerLevel l=new ServerLevel();static BlockPos p=new BlockPos(1,2,3),q=new BlockPos(4,2,3);static ServerPlayer op=new ServerPlayer(l);
 static CrewRackTarget rack;static void lock(long id){
  var s=new CrewRadarSession(l);s.antenna=new com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity();s.epoch=3;
  var span=new RadarSpan(id,0,1,990,1010,1,1,1000,70,0,0,0,0,10,10,10,1000,"fixture",false,true,false);
  s.memory.observe(span,1,l.tick-20,false);s.memory.select(id,l.tick-20);s.memory.lock(l.tick-20);
  for(long t=l.tick-20;t<=l.tick;t++)s.memory.observe(span,1,t,true);CrewRadar.session=s;
 }
 static Projectile shot(){var e=new Farmissile1tansheEntity(l);e.getPersistentData().putLong("target_ship",999);e.getPersistentData().putLong("ai_target_ship",888);e.getPersistentData().putBoolean("radaraddon_gps_only",true);e.getPersistentData().putBoolean("坐标模式",true);return e;}
 static boolean fire(Projectile e){return rack.fire(op,()->RackNativeFire.add(l,p,e));}
 public static void main(String[] args){
  CrewGun.operator=op;l.ships.put(p,1L);l.ships.put(q,1L);var state=new BlockState(new Block(true,true),1);state.kind=14;l.states.put(p,state);l.cells.put(p,new BlockEntity(p,state));rack=new CrewRackTarget(l,1L,null,p);lock(202);
  var e=shot();l.callback=()->{ok(l.last.getPersistentData().getLong("target_ship")==202,"frozen target visible before Join");ok(!l.last.getPersistentData().contains("ai_target_ship")&&!l.last.getPersistentData().getBoolean("radaraddon_gps_only")&&!l.last.getPersistentData().contains("坐标模式"),"old steering released before Join");ok(WeaponAssignment.calls==0,"no global allocation before admission");};
  ok(fire(e),"accepted native shot");l.callback=null;
  ok(e.owner==op&&WeaponAssignment.calls==1&&WeaponAssignment.last==e&&WeaponAssignment.hit.shipId()==202&&WeaponAssignment.hit.sensorPos().equals(CrewRadar.session.antenna.getBlockPos())&&WeaponAssignment.hit.source()==TrackFileSource.TRACKING_RADAR,"accepted exact object and actual antenna");
  var cue=e.getPersistentData().getCompound("CrewRadarLaunch");ok(CrewRadarLaunch.matches(CrewRadar.session,cue,202,l.tick),"real NBT cue");
  lock(202);ok(!CrewRadarLaunch.matches(CrewRadar.session,cue,202,l.tick),"new session invalidates same target");
  for(int kind:new int[]{12,14,17,20,67,72,73,74,83,87}){state.kind=(byte)kind;l.powered=false;ok(!rack.radarReady()&&!rack.fire(op,()->{throw new AssertionError("dispatch without radar lock");}),"radar physical role "+kind);l.powered=true;}
  for(int kind:new int[]{0,1,4,5,7,10,11,13,15,16,21,22,23,30,80,81,82,84}){state.kind=(byte)kind;l.powered=false;ok(rack.radarReady(),"independent seeker "+kind);l.powered=true;}state.kind=14;
  l.air=false;ok(!rack.radarReady()&&!fire(shot()),"air-only weapon rejects ground");state.kind=12;ok(rack.radarReady()&&fire(new Groundmissile3tansheEntity(l)),"SAM preserves native surface capability");l.air=true;state.kind=14;
  var bodies=new Projectile[]{new Farmissile1tansheEntity(l),new Farmissile2tansheEntity(l),new Missile2tansheEntity(l),new FleetCruisemissileEntity(l)};
  for(var body:bodies)ok(fire(body),"actual class accepted "+body.getClass().getSimpleName());
  for(var kind:new AamKind[]{AamKind.NONE,AamKind.IR_FOX2,AamKind.AA_IR_RADAR,AamKind.VLS_SAM}){var body=new Projectile(l);kind.tag(body);ok(!fire(body),"wrong physical kind "+kind);}
  var oldVls=new Groundmissile2tansheEntity(l);AamKind.SARH_FOX1.tag(oldVls);ok(!fire(oldVls),"old corrupt VLS tag cannot create SARH");
  for(String key:new String[]{LaserSpotGuidance.NBT_FROM_POD,LaserSpotGuidance.NBT_MANUAL}){var body=shot();body.getPersistentData().putBoolean(key,true);var before=body.getPersistentData().copy();ok(!fire(body)&&body.getPersistentData().equals(before),"preserve laser/manual contract "+key);}
  var optical=shot();OpticalWeaponService.contexts.put(optical,new OpticalWeaponService.Context(WeaponSeekerMode.LASER,net.minecraft.world.phys.Vec3.ZERO));ok(!fire(optical)&&optical.getPersistentData().getLong("target_ship")==999,"preserve optical contract");
  l.admit=false;var rejected=shot();int calls=WeaponAssignment.calls;l.callback=()->{MissileGuidanceSystem.TRACK_DATA.put(l.last.getUUID(),l.last);ActiveMissileIndex.ids.add(l.last.getUUID());};
  ok(!fire(rejected)&&WeaponAssignment.calls==calls&&!MissileGuidanceSystem.TRACK_DATA.containsKey(rejected.uuid)&&!ActiveMissileIndex.ids.contains(rejected.uuid)&&!rejected.getPersistentData().contains("target_ship"),"cancel after Join removes enrollment, no assignment");l.admit=true;l.callback=null;
  var thrown=shot();try{rack.fire(op,()->CrewRackRadarLaunch.admit(l,p,thrown,()->{ActiveMissileIndex.ids.add(thrown.uuid);throw new IllegalStateException("native");}));throw new AssertionError("exception swallowed");}catch(IllegalStateException expected){}
  ok(!ActiveMissileIndex.ids.contains(thrown.uuid)&&!thrown.getPersistentData().contains("target_ship")&&fire(shot()),"failure cleanup releases scope");
  for(int mutation=0;mutation<6;mutation++){lock(202);int m=mutation;var body=shot();ok(!rack.fire(op,()->{switch(m){case 0->CrewRadar.session.epoch++;case 1->lock(202);case 2->lock(303);case 3->l.powered=false;case 4->l.tick+=5;case 5->CrewRadar.session.memory.lock(l.tick);}return CrewRackRadarLaunch.admit(l,p,body,()->{throw new AssertionError("stale cue dispatched");});}),"scope changed before creation "+m);l.powered=true;lock(202);}
  calls=WeaponAssignment.calls;l.callback=()->{l.last.getPersistentData().putBoolean(LaserSpotGuidance.NBT_FROM_POD,true);l.last.getPersistentData().remove("target_ship");};
  var transferred=shot();ok(fire(transferred)&&WeaponAssignment.calls==calls&&!transferred.getPersistentData().contains("target_ship"),"Join ownership change is not overwritten after acceptance");l.callback=null;
  var other=shot();ok(rack.fire(op,()->CrewRackRadarLaunch.admit(l,q,other,()->true))&&other.getPersistentData().getLong("target_ship")==999,"another source is untouched");
  ok(!fire(new Farmissile1tansheEntity(new ServerLevel())),"cross-level projectile");
  rack.fire(op,()->CrewRackRadarLaunch.admit(l,p,shot(),()->{ok(!fire(shot())&&!CrewRackRadarLaunch.admit(l,p,shot(),()->true),"nested scope/admission blocked");return false;}));
  op.alive=false;ok(!fire(shot()),"dead operator");op.alive=true;op.spectator=true;ok(!fire(shot()),"spectator");op.spectator=false;
  CrewGun.holds=false;ok(!fire(shot()),"lost crew hold");CrewGun.holds=true;CrewGun.operator=new ServerPlayer(l);ok(!fire(shot()),"other operator");CrewGun.operator=op;
  com.yourname.radaraddon.airborne.PendingPgBind.active=true;ok(!fire(shot()),"another mission owns native scope");com.yourname.radaraddon.airborne.PendingPgBind.active=false;
  l.live=false;ok(!rack.fire(op,()->true)&&!rack.radarReady(),"FakeLevel gate");l.live=true;l.radar=false;l.powered=false;
  var original=shot();calls=WeaponAssignment.calls;ok(fire(original)&&original.getPersistentData().getLong("target_ship")==999&&WeaponAssignment.calls==calls,"no crew antenna preserves original launch");l.radar=true;l.powered=true;
  var ace=new com.simibubi.create.content.contraptions.AbstractContraptionEntity(l);ace.c.anchor=p;
  ace.c.blocks.put(BlockPos.ZERO,new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo(BlockPos.ZERO,state,l.cells.get(p).saveWithFullMetadata()));
  var carried=new CrewRackTarget(l,1L,ace,p);l.powered=false;ok(!carried.radarReady()&&!carried.fire(op,()->true),"carried local source same readiness gate");l.powered=true;ok(carried.fire(op,()->RackNativeFire.add(l,p,shot())),"carried exact original address");
  var backend=new CrewFixedRackBackend().weapons(l,1L).get(0).backend();l.powered=false;ok(backend.readout(l,1L).reason()==CrewGunRules.R_NO_LOCK&&!backend.readout(l,1L).ready(),"fixed HUD reason");l.powered=true;
  System.out.println("PASS "+checks+" production rack radar/cue/memory/adapter/receipt checks (explicit world/crew/assignment boundaries)");
 }
}'''

FILES={name:(ROOT/path).read_text(encoding='utf-8') for name,path in {
 'CrewRackRadarLaunch':'crew/CrewRackRadarLaunch.java','CrewRackRadarScope':'crew/CrewRackRadarScope.java',
 'CrewRadarLaunch':'crew/CrewRadarLaunch.java','CrewRadarSession':'crew/CrewRadarSession.java',
 'CrewRadarMemory':'crew/CrewRadarMemory.java','CrewRadarContact':'crew/CrewRadarContact.java',
 'CrewRackTarget':'crew/backend/CrewRackTarget.java','CrewFixedRackBackend':'crew/backend/CrewFixedRackBackend.java',
 'CrewRackGps':'bread/cannon/CrewRackGps.java','CrewRackGpsScope':'bread/cannon/CrewRackGpsScope.java',
 'ContraptionSnapshots':'contraption/ContraptionSnapshots.java','RackNativeFire':'bread/cannon/RackNativeFire.java',
 'RackNativeShot':'bread/cannon/RackNativeShot.java','CrewShipBlocks':'crew/CrewShipBlocks.java','AamKind':'guidance/aam/AamKind.java',
 'MediumAamSource':'guidance/aam/MediumAamSource.java','FleetRackKinds':'fleet/FleetRackKinds.java'}.items()}

def run(files,stubs,main,mutants=()):
    cp=Path(os.environ.get('RADAR_RACKS_CP',CP_FILE)).read_text(encoding='utf-8-sig').strip()
    with tempfile.TemporaryDirectory(prefix='crew-rack-radar-') as tmp:
        sources=[]
        for name,body in stubs.items():
            package,simple=name.rsplit('.',1);p=Path(tmp)/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
            p.write_text('package '+package+';\n'+body,encoding='utf-8');sources.append(str(p))
        for name,body in files.items():
            p=Path(tmp)/(name+'.java');p.write_text(body,encoding='utf-8');sources.append(str(p))
        def javac(paths):
            r=subprocess.run(['javac','-encoding','UTF-8','-cp',tmp+os.pathsep+cp,'-d',tmp,*paths],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        javac(sources);cmd=['java','-cp',tmp+os.pathsep+cp,main]
        r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
        for name,old,new in mutants:
            assert old in files[name];p=Path(tmp)/(name+'.java');p.write_text(files[name].replace(old,new,1),encoding='utf-8');javac([str(p)])
            r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError' in r.stderr,(name,old,r.stdout,r.stderr)
            print('KILLED',name,old[:72]);p.write_text(files[name],encoding='utf-8');javac([str(p)])

if __name__=='__main__':
    run({**FILES,'RackRadarTest':TEST},S,B+'crew.RackRadarTest',[
      ('CrewRackRadarLaunch','MissileGuidanceSystem.releaseToBreadGps(entity);',''),
      ('CrewRackRadarLaunch','if(!prepare(scope,entity)) return false;',''),
      ('CrewRadarLaunch','s.epoch==cue.getLong("Epoch")','true'),
      ('CrewRackRadarLaunch','if(!accepted) {','if(false) {'),
      ('CrewRackTarget','case 14,17,20 ->','case 14,17 ->'),
      ('CrewFixedRackBackend','if(loaded && (!gps(level,ship).radarReady()||!gps(level,ship).irReady()||!gps(level,ship).armReady()))','if(false)'),
    ])
