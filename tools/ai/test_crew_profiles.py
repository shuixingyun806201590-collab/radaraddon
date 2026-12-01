"""Production profile persistence, backend dispatch and native plan stamping.

World, MC entity, Create/VS, radar measurement and spawn admission are explicit doubles.
Scan/Layout/Build/Mount/FirePlan/backend are whole sources. Launch transaction, stampPlan,
copyGps, clearAim, writeAim and worldAim are extracted unchanged. No native flight/render claim.
"""
from pathlib import Path
import os,re,subprocess,tempfile
from test_crew_ordinance import ROOT,B,method,SHIM,HARNESS
from test_crew_ordinance_backend import STUBS as BASE

S=dict(BASE)
S['net.minecraft.world.entity.Entity']='''public class Entity {
 public net.minecraft.world.level.Level world;public net.minecraft.world.level.Level level(){return world;}
 public net.minecraft.nbt.CompoundTag getPersistentData(){throw new AssertionError("use actual fixture missile data");} }'''
S[B+'ordnance.OrdinanceMissileEntity']=S[B+'ordnance.OrdinanceMissileEntity'].replace('class OrdinanceMissileEntity {','class OrdinanceMissileEntity extends net.minecraft.world.entity.Entity {').replace('OrdinanceMissileEntity(Object t,Object l){}','OrdinanceMissileEntity(Object t,Object l){world=(net.minecraft.world.level.Level)l;}')
S[B+'vs2.VS2ShipOps']='public class VS2ShipOps {public static boolean looksLikeShipyardCoord(net.minecraft.world.phys.Vec3 p){return false;}}'
S[B+'vs2.VS2ReflectionHelper']='public class VS2ReflectionHelper {public static net.minecraft.world.phys.Vec3 worldPosForFlightTicket(Object l,double x,double y,double z){return new net.minecraft.world.phys.Vec3(x,y,z);}}'
# This boundary answers only fresh fixture contacts, as production CrewRadar.locked requires.
S[B+'crew.CrewRadar']=S[B+'crew.CrewRadar'].replace('return lock;','return lock!=null&&lock.memory.fireContact(((net.minecraft.server.level.ServerLevel)l).getGameTime())!=null?lock:null;')
launch=(ROOT/'ordnance/OrdinanceLaunch.java').read_text(encoding='utf-8')
stamp=method(launch,'private static void stampPlan(')
keys=set(re.findall(r'OrdinanceBallisticFlight\.(NBT_\w+)',stamp))
extra=''.join(f'public static final String {k}="{k}";' for k in sorted(keys) if k not in S[B+'ordnance.OrdinanceBallisticFlight'])
S[B+'ordnance.OrdinanceBallisticFlight']=S[B+'ordnance.OrdinanceBallisticFlight'][:-1]+extra+'}'
native=SHIM.replace('import javax.annotation.Nullable;','import javax.annotation.Nullable;import net.minecraft.world.entity.Entity;import com.yourname.radaraddon.vs2.VS2ReflectionHelper;')
native=native.replace(method(native,'static void stampPlan('),stamp)
native=native.replace(method(native,'static void copyGps('),method(launch,'private static void copyGps(CompoundTag src, CompoundTag dst, @Nullable ServerLevel sl)'))
native=native.replace(method(native,'static void writeAim('),method(launch,'private static void writeAim('))
native=native[:-1]+method(launch,'private static void clearAim(')+method(launch,'private static Vec3 worldAim(')+'''
 // World-contact resolving is a boundary: leave the explicit freshly measured plan point for native stampPlan.
 static void writeShipAim(Entity m,long ship){}
}'''

TEST='''package com.yourname.radaraddon.ordnance;
import com.yourname.radaraddon.crew.*;import com.yourname.radaraddon.crew.backend.*;import com.yourname.radaraddon.turret.*;
import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.entity.BlockEntity;import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import com.simibubi.create.content.contraptions.*;import java.util.*;
public class ProfilesTest {
 static int checks;static void ok(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
 static CrewGunBackend find(ServerLevel l,OrdinanceMount m){return new CrewOrdinanceBackend().weapons(l,1).stream().filter(w->w.position().equals(m.original())).findFirst().orElseThrow().backend();}
 static void loader(){BlockEntity.loader=(p,s,n)->{
  var kind=((OrdinancePartBlock)s.getBlock()).kind();BlockEntity be=kind==OrdinanceKind.MOTOR?new OrdinanceEngineBlockEntity(p,s):kind==OrdinanceKind.CHARGE?new OrdinanceTankBlockEntity(p,s):new OrdinanceCoreBlockEntity(p,s);
  be.getPersistentData().putAll(n.getCompound("ForgeData"));return be;};}
 public static void main(String[] args){
 for(boolean moving:new boolean[]{false,true})for(Direction dir:Direction.values())for(int mode=0;mode<5;mode++){
  CrewRadar.installed=false;CrewRadar.lock=null;var l=new ServerLevel();var e=moving?new AbstractContraptionEntity(l):null;
  TurretGunPort.ring=moving?new TurretRingBlockEntity():null;CrewRackTurretBackend.nodes=moving?List.of(e):List.of();CrewRackTurretBackend.error=0;
  var m=OrdinanceTest.add(l,e,BlockPos.ZERO,dir,OrdinanceKind.NOSE);var other=OrdinanceTest.add(l,e,new BlockPos(30,30,30),dir,OrdinanceKind.NOSE_AP);
  if(moving)for(var actor:e.c.actors.values())actor.context.blockEntityData=actor.getLeft().nbt().copy();
  var w=find(l,m);var core=m.layout().corePos();var be=m.block(core);be.getPersistentData().putString("频道","laser-9");
  ok(w.profile(l,1).selected()==0&&w.profile(l,1).supported()==31,"old assembly default AUTO with actual radar capabilities");
  w.profile(l,1,mode);ok(w.profile(l,1).selected()==mode&&other.profile()==0,"current physical missile only");
  for(int bad:new int[]{-1,5,32,255,Integer.MAX_VALUE}){w.profile(l,1,bad);ok(m.profile()==mode,"invalid mode cannot change persisted choice");}
  if(moving){
   ok(e.c.blocks.get(core).nbt().getCompound("ForgeData").getInt(OrdinanceMount.NBT_CREW_PROFILE)==mode,"mode alone updates block snapshot before any GPS edit");
   ok(e.c.getActorAt(core).context.blockEntityData.getCompound("ForgeData").getInt(OrdinanceMount.NBT_CREW_PROFILE)==mode,"mode alone updates actor snapshot");
   loader();e.c.presentBlockEntities.clear();ok(m.profile()==mode,"mode-only reload cannot depend on a later GPS save");
  }
  if(mode==1||mode==2||mode==4)ok(w.readout(l,1).reason()==CrewGunRules.R_NO_TARGET&&!w.fire(l,1,100)&&m.present(),"explicit trajectory cannot launch without GPS");
  if(mode==3)ok(w.readout(l,1).reason()==CrewGunRules.R_NO_LOCK&&!w.fire(l,1,100),"explicit SAM needs actual fresh radar even if none fitted");
  w.target(l,1,Vec3.ZERO);ok(m.profile()==mode&&m.target()!=null&&m.target().lengthSqr()==0,"GPS and profile do not overwrite one another");
  if(moving){
   ok(l.writes==0,"no local world writes while mounted");
   ok(e.c.blocks.get(core).nbt().getCompound("ForgeData").getInt(OrdinanceMount.NBT_CREW_PROFILE)==mode,"block snapshot follows profile");
   ok(e.c.getActorAt(core).context.blockEntityData.getCompound("ForgeData").getInt(OrdinanceMount.NBT_CREW_PROFILE)==mode,"movement actor snapshot follows profile");
   loader();e.c.presentBlockEntities.clear();ok(m.profile()==mode&&m.target()!=null&&m.target().lengthSqr()==0,"server NBT-only reload keeps mode and explicit origin");
  }
  if(mode==3){
   ok(!w.fire(l,1,100),"programmed GPS cannot bypass explicit SAM lock");
   CrewRadar.installed=true;CrewRadar.lock=new CrewRadarSession();CrewRadar.lock.memory.contact=new CrewRadarContact(77,new Vec3(400,500,600),Vec3.ZERO,false,95);
   ok(!w.fire(l,1,100),"stale measured contact cannot launch");
   CrewRadar.lock.memory.contact=new CrewRadarContact(77,new Vec3(400,500,600),Vec3.ZERO,false,100);
  }
  w.take(l,1,100);l.admit=false;ok(!w.fire(l,1,100)&&m.present()&&m.profile()==mode,"rejected admission preserves configured missile");
  l.admit=true;ok(w.fire(l,1,100)&&!m.present()&&other.present(),"native success consumes selected missile only");
  var n=l.spawned.getPersistentData();ok(n.getByte(OrdinanceBallisticFlight.NBT_PF)==mode,"native stampPlan receives chosen profile");
  ok(l.spawned.lit==(mode!=4)&&n.getBoolean(OrdinanceBallisticFlight.NBT_ENG)==(mode!=4),"native ALBM begins unlit; other modes ignite");
  ok(n.getString("频道").equals("laser-9"),"installed receiver channel kept under every explicit plan");
  if(mode==3)ok(n.getLong("target_ship")==77&&n.getDouble("target_x")==400&&!n.getBoolean(OrdinanceBallisticFlight.NBT_FIXED_POINT),"SAM receives measured target, not stale GPS");
  else ok(n.getLong("target_ship")==0&&n.getDouble("target_x")==0&&n.getBoolean(OrdinanceBallisticFlight.NBT_FIXED_POINT),"explicit world origin keeps its marker in native plan");
 }
 CrewRadar.installed=false;CrewRadar.lock=null;TurretGunPort.ring=null;CrewRackTurretBackend.nodes=List.of();
 var l=new ServerLevel();var m=OrdinanceTest.add(l,null,new BlockPos(100,80,100),Direction.SOUTH,OrdinanceKind.NOSE);var other=OrdinanceTest.add(l,null,new BlockPos(120,80,100),Direction.SOUTH,OrdinanceKind.NOSE);
 var w=find(l,m);var group=new CrewWeaponGroup(List.of(w,find(l,other)));group.profile(l,1,2);ok(m.profile()==2&&other.profile()==0,"real backend group touches only primary");
 w.profile(l,1,0);ok(!m.block(m.layout().corePos()).getPersistentData().contains(OrdinanceMount.NBT_CREW_PROFILE),"AUTO removes optional key for old-save compatibility");
 var core=m.layout().corePos();var state=new OrdinancePartBlock(OrdinanceKind.GUIDE_LASER).defaultBlockState();l.states.put(core,state);var laser=new OrdinanceCoreBlockEntity(core,state);l.cells.put(core,laser);
 ok(!w.profile(l,1).supports(3),"laser module cannot be converted to radar seeker by mode packet");w.profile(l,1,3);ok(m.profile()==0,"unsupported SAM setter ignored");
 laser.getPersistentData().putInt(OrdinanceMount.NBT_CREW_PROFILE,3);ok(m.profile()==0,"unsupported saved mode falls back to original AUTO");
 laser.getPersistentData().putInt(OrdinanceMount.NBT_CREW_PROFILE,256);ok(m.profile()==0,"corrupt saved integer is not byte-wrapped to another mode");
 System.out.println("PASS "+checks+" production mode persistence / native plan / backend transaction checks (explicit runtime boundaries)");
 }
}'''

def run(mutation=None):
    cp=Path('C:/Users/3k9s/.codex/build-cache/radar-import-1201/racks-classpath.txt').read_text(encoding='utf-8').strip()
    files={n:(ROOT/f'ordnance/{n}.java').read_text(encoding='utf-8') for n in ['OrdinanceScan','OrdinanceLayout','OrdinanceBuild','OrdinanceMount','OrdinanceFirePlan']}
    files.update(OrdinanceKind=(ROOT/'ordnance/OrdinanceKind.java').read_text(encoding='utf-8').split('\tpublic BlockState visualState()')[0]+'}',
                 OrdinanceLaunch=native.replace('%METHOD%',method(launch,'public static boolean tryFireExact(')),OrdinanceTest=HARNESS,ProfilesTest=TEST,
                 CrewOrdinanceBackend=(ROOT/'crew/backend/CrewOrdinanceBackend.java').read_text(encoding='utf-8'))
    if mutation:
        name,old,new=mutation;assert old in files[name],old;files[name]=files[name].replace(old,new,1)
    with tempfile.TemporaryDirectory(prefix='crew-profiles-') as tmp:
        work=Path(tmp);sources=[]
        for name,body in S.items():
            package,simple=name.rsplit('.',1);p=work/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True);p.write_text(f'package {package};\n{body}',encoding='utf-8');sources.append(str(p))
        for name,body in files.items():
            p=work/(name+'.java');p.write_text(body,encoding='utf-8');sources.append(str(p))
        sources += [str(ROOT/n) for n in ['turret/TurretLease.java','ai/ground/gun/GroundGunHold.java','contraption/ContraptionSnapshots.java']]
        r=subprocess.run(['javac','-encoding','UTF-8','-cp',cp,'-d',tmp,*sources],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        return subprocess.run(['java','-cp',tmp+os.pathsep+cp,B+'ordnance.ProfilesTest'],capture_output=True,text=True,encoding='utf-8')

def main():
    result=run();print(result.stdout,end='');assert not result.returncode,result.stderr
    mutants=[
        ('CrewOrdinanceBackend','plan.profile=m.profile();',''),
        ('CrewOrdinanceBackend','if(OrdinanceFirePlan.needsGps(m.profile()) && m.target()==null)','if(false)'),
        ('OrdinanceMount','saveCore(layout,be);',''),
        ('OrdinanceLaunch','data.putString("\\u9891\\u9053",guidance.getString("\\u9891\\u9053"));','{}'),
    ]
    for mutant in mutants:
        result=run(mutant);assert result.returncode and 'AssertionError' in result.stderr,(mutant,result.stdout,result.stderr)
        print('KILLED',mutant[0],mutant[1][:75])

if __name__=='__main__':main()
