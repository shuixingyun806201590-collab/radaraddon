"""Multiple production IR/ARM sessions through the actual group fire loop. Native scans/add/world are boundaries."""
from pathlib import Path
import os,subprocess,tempfile
import test_crew_ir as ir
import test_crew_arm as arm
from test_crew_fixed_native import method,CP_FILE
P=ir.P;SRC=ir.SRC

def models(base,arm_mode):
 s=dict(base);key=P+'crew/CrewGun.java';s[key]=s[key].replace('public static boolean seekerAccess', 'public static final java.util.Set<net.minecraft.core.BlockPos> members=new java.util.HashSet<>();\n public static boolean seekerAccess')
 s[key]=s[key].replace('return opticalAccess(p,v,e,source);','return p!=null&&allowed&&e==epoch&&p.serverLevel().ship==v&&(source.equals(selected)||members.contains(source));')
 s[key]=s[key].replace('return true;}','return source.equals(selected)&&e==epoch&&l.ship==v;}',1)
 return s

group_text=(SRC/'crew/CrewWeaponGroup.java').read_text(encoding='utf-8')
group='''class MemberGroup {
 private final List<MemberWeapon> weapons;private final boolean sequential;private int next;
 MemberGroup(List<MemberWeapon> w,boolean s){weapons=w;sequential=s;}
'''+ '\n'.join(method(group_text,k) for k in ['public boolean fire(','public boolean firePending(','public boolean pollFire('])+'}\n'

IR_BODY='''
 static List<CrewRackTarget> setup(){reset();CrewGun.members.clear();IrSceneScan.byOrigin.clear();IrScanBudget.limit=Integer.MAX_VALUE;
  var mounts=new ArrayList<CrewRackTarget>();for(int i=0;i<3;i++){var m=i==0?rack:new CrewRackTarget(new BlockPos(30+i,2,3));m.origin=new Vec3(i*1000,0,0);mounts.add(m);CrewGun.members.add(m.position());
   var h=new IrHeatSource(IrHeatSource.SHIP,"ship:"+(20+i),m.origin.add(new Vec3(0,0,100)),Vec3.ZERO,3);h.shipId=20+i;IrSceneScan.byOrigin.put(m.origin.x,List.of(h));CrewIrService.toggle(op,1,8,m);}
  return mounts;}
 public static void main(String[]args){
  op.seat=new CrewSeatEntity(p,1);var mounts=setup();tick(2);
  ok(mounts.stream().allMatch(m->CrewIrService.enabled(l,m.position())&&CrewIrService.ready(l,m.position())),"three independent heads remain active and capture");
  int packets=CrewNetwork.packets.size();CrewIrService.toggle(op,1,8,mounts.get(1));ok(!CrewIrService.enabled(l,mounts.get(1).position())&&CrewIrService.ready(l,p),"toggle secondary does not close primary");
  ok(CrewNetwork.packets.size()==packets,"secondary toggle never overwrites primary HUD");CrewIrService.toggle(op,1,8,mounts.get(1));tick(2);
  var weapons=new ArrayList<MemberWeapon>();for(var m:mounts)weapons.add(new MemberWeapon(m));var salvo=new MemberGroup(weapons,false);
  ok(salvo.fire(l,1L,l.time)&&weapons.stream().allMatch(w->w.shots==1),"actual group salvo launches each native capture");
  for(int i=0;i<3;i++)ok(weapons.get(i).body.getPersistentData().getLong(IrSeekerFlight.NBT_CUE_SHIP)==20+i,"exact per-head native receipt "+i);
  ok(!salvo.fire(l,1L,l.time)&&!PendingPgBind.active(),"spent group cannot repeat and leaves no shared mission");
  mounts=setup();tick(2);weapons=new ArrayList<>();for(var m:mounts)weapons.add(new MemberWeapon(m));var sequence=new MemberGroup(weapons,true);
  for(int i=0;i<3;i++){ok(sequence.fire(l,1L,l.time),"actual sequential shot "+i);for(int j=0;j<3;j++)ok(weapons.get(j).shots==(j<=i?1:0),"round robin advances only native shot "+i+"/"+j);}
  mounts=setup();tick(2);var isolated=mounts.get(1);CrewGun.members.remove(isolated.position());tick(2);
  ok(!CrewIrService.enabled(l,isolated.position())&&CrewIrService.ready(l,p)&&CrewIrService.ready(l,mounts.get(2).position()),"member removal invalidates only its head");
  mounts=setup();IrScanBudget.limit=1;IrSceneScan.sampled.clear();tick(12);
  ok(IrSceneScan.sampled.size()==3,"oldest real sample scheduling prevents native-budget starvation");
  l.budget=false;tick(8);ok(mounts.stream().noneMatch(m->CrewIrService.ready(l,m.position())),"budget refusal never fabricates fresh captures");
  ok(mounts.stream().allMatch(m->CrewIrService.indication(l,m.position()).state()==IrCaptureRules.STALE),"member indications expire with actual sample");
  CrewGun.epoch++;tick(2);ok(mounts.stream().noneMatch(m->CrewIrService.enabled(l,m.position())),"weapon epoch closes every old group head");
  System.out.println("PASS "+checks+" multi-head IR/native group fire/fair-budget checks; native scan and entity add are boundaries");
 }
}
class MemberWeapon {
 final CrewRackTarget mount;int shots;Projectile body;
 MemberWeapon(CrewRackTarget m){mount=m;}public boolean present(ServerLevel l,Object s){return mount.loaded;}
 public CrewGunReadout readout(ServerLevel l,Object s){return new CrewGunReadout(CrewIrService.ready(l,mount.position()),mount.loaded,false,0);}
 public boolean firePending(ServerLevel l,Object s){return false;}public boolean pollFire(ServerLevel l,Object s,long t){return false;}
 public boolean fire(ServerLevel l,Object s,long t){body=new Projectile(l);return CrewIrService.fire(l,mount.position(),CrewGun.operator,()->{
  boolean accepted=CrewIrService.admit(l,mount.position(),body,()->true);if(accepted){mount.loaded=false;shots++;}return accepted;});}
}
'''+group

ARM_BODY='''
 public static void main(String[]args){
  reset();op.seat=new CrewSeatEntity(source,1);CrewGun.members.clear();var m2=new CrewRackTarget(other);CrewGun.members.add(other);
  put(new BlockPos(20,0,0),3,new Vec3(10,0,100));CrewArmService.action(op,1,8,m2,CrewArmActionPacket.CYCLE,false);CrewArmService.action(op,1,8,m2,CrewArmActionPacket.CYCLE,false);
  ok(CrewArmService.ready(l,source)&&CrewArmService.ready(l,other),"opening secondary preserves primary ARM selection");
  ok(CrewArmService.get(l,source).head.selected().ship()==2&&CrewArmService.get(l,other).head.selected().ship()==3,"same platform keeps different native emitter choices");
  int packets=CrewNetwork.packets.size();CrewArmService.action(op,1,8,m2,CrewArmActionPacket.CLEAR,false);
  ok(!CrewArmService.ready(l,other)&&CrewArmService.ready(l,source)&&CrewNetwork.packets.size()==packets,"secondary clear is isolated from primary lock/HUD");
  CrewArmService.action(op,1,8,m2,CrewArmActionPacket.CYCLE,false);CrewArmService.action(op,1,8,m2,CrewArmActionPacket.CYCLE,false);
  var a=new MemberWeapon(rack);var b=new MemberWeapon(m2);var salvo=new MemberGroup(List.of(a,b),false);
  ok(salvo.fire(l,1L,l.time)&&a.shots==1&&b.shots==1&&a.body.target==2&&b.body.target==3,"actual group salvo hands each exact ARM its own selected emitter");
  reset();CrewGun.members.clear();m2=new CrewRackTarget(other);CrewGun.members.add(other);put(new BlockPos(20,0,0),3,new Vec3(10,0,100));
  CrewArmService.action(op,1,8,m2,CrewArmActionPacket.CYCLE,false);CrewArmService.action(op,1,8,m2,CrewArmActionPacket.CYCLE,false);
  EmitterWatch.silent.add(emitter);l.time+=5;CrewArmService.tick(new net.minecraftforge.event.TickEvent.LevelTickEvent(net.minecraftforge.event.TickEvent.Phase.END,l));
  ok(CrewArmService.indication(l,source).state()==2&&CrewArmService.indication(l,other).state()==1,"independent memory and radiating lock indications");
  a=new MemberWeapon(rack);b=new MemberWeapon(m2);var seq=new MemberGroup(List.of(a,b),true);
  ok(seq.fire(l,1L,l.time)&&a.shots==1&&b.shots==0,"first ARM sequential shot");ok(seq.fire(l,1L,l.time)&&b.shots==1&&b.body.target==3,"second ARM sequential shot retains own emitter");
  reset();CrewGun.members.add(other);m2=new CrewRackTarget(other);CrewArmService.action(op,1,8,m2,CrewArmActionPacket.CYCLE,false);CrewGun.members.remove(other);
  ok(!CrewArmService.ready(l,other)&&CrewArmService.ready(l,source),"removed member cannot retain ARM authority");
  CrewGun.epoch++;ok(!CrewArmService.ready(l,source),"old epoch cannot retain primary or member target");
  System.out.println("PASS "+checks+" multi-head ARM/native group fire/independent selection checks; source/world/add are boundaries");
 }
}
class MemberWeapon {
 final CrewRackTarget mount;int shots;Entity body;
 MemberWeapon(CrewRackTarget m){mount=m;}public boolean present(ServerLevel l,Object s){return mount.loaded;}
 public CrewGunReadout readout(ServerLevel l,Object s){return new CrewGunReadout(CrewArmService.ready(l,mount.position()),mount.loaded,false,0);}
 public boolean firePending(ServerLevel l,Object s){return false;}public boolean pollFire(ServerLevel l,Object s,long t){return false;}
 public boolean fire(ServerLevel l,Object s,long t){body=new Entity(l);return CrewArmLaunch.fire(l,mount.position(),CrewGun.operator,()->{
  boolean accepted=CrewArmLaunch.admit(l,mount.position(),body,()->true);if(accepted){mount.loaded=false;shots++;}return accepted;});}
}
'''+group

def run(mode):
 isarm=mode=='ARM';base=arm if isarm else ir;s=models(base.S,isarm)
 if isarm:
  names=['crew/'+n for n in ['CrewWeaponSensorState','CrewArmService','CrewArmHead','CrewArmContact','CrewArmSession','CrewArmCue','CrewArmLaunch','CrewArmLaunchScope','CrewArmBearing','CrewArmStatePacket','CrewArmActionPacket','CrewOpticalFrame']]+['fleet/FleetRackKinds','guidance/RadiatingEmitterEntry','guidance/RadiatingEmitterKind']
  cp=CP_FILE.read_text(encoding='utf-8').strip();body=ARM_BODY
 else:
  names=['crew/'+n for n in ['CrewWeaponSensorState','CrewIrService','CrewIrSession','CrewIrLaunchScope','CrewIrStatePacket','CrewOpticalFrame','CrewGunIntent','CrewGunLast']]+['fleet/FleetRackKinds','airborne/PendingPgBind','guidance/aam/IrCaptureKey','guidance/aam/IrCaptureRules','guidance/aam/IrCaptureDetail','guidance/aam/IrLaunchReceipt']
  names+=['guidance/ir/'+n for n in ['IrRackSeeker','IrRackJudge','IrRackView','IrRackSeekerState','IrSeekerState','IrSeekerStep','IrSeekerLogic','IrSeekerSpec','IrCue','IrHeatSource']]
  cp='';body=IR_BODY
  key=P+'crew/backend/CrewRackTarget.java';s[key]=s[key].replace('public final net.minecraft.core.BlockPos pos;', 'public net.minecraft.world.phys.Vec3 origin=net.minecraft.world.phys.Vec3.ZERO;public final net.minecraft.core.BlockPos pos;').replace('CrewOpticalFrame(net.minecraft.world.phys.Vec3.ZERO,','CrewOpticalFrame(origin,')
  key=P+'guidance/ir/IrSceneScan.java';s[key]=s[key].replace('public static java.util.List<IrHeatSource> heat=', 'public static final java.util.Map<Double,java.util.List<IrHeatSource>> byOrigin=new java.util.HashMap<>();public static final java.util.Set<Double> sampled=new java.util.HashSet<>();public static java.util.List<IrHeatSource> heat=').replace('return heat;','sampled.add(origin.x);return byOrigin.getOrDefault(origin.x,heat);')
  s[P+'guidance/ir/IrScanBudget.java']='''package com.yourname.radaraddon.guidance.ir;public class IrScanBudget {public static int limit=Integer.MAX_VALUE,used;public static long tick;public static boolean tryAcquire(net.minecraft.server.level.ServerLevel l){if(tick!=l.time){tick=l.time;used=0;}return l.budget&&used++<limit;}}'''
 names+=['crew/CrewGunReadout']
 test=base.TEST[:base.TEST.index(' public static void main(')].replace('Crew'+mode.title()+'Test','Member'+mode+'Test')+body
 classname='Member'+mode+'Test'
 files={P+n+'.java':(SRC/(n+'.java')).read_text(encoding='utf-8') for n in names};files[P+'crew/'+classname+'.java']=test
 with tempfile.TemporaryDirectory(prefix='crew-member-'+mode.lower()+'-') as tmp:
  out=Path(tmp);paths=[];classpath=tmp+(os.pathsep+cp if cp else '')
  for key,value in {**s,**files}.items():
   f=out/key;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(value,encoding='utf-8');paths.append(str(f))
  def compile(paths):
   r=subprocess.run(['javac','-encoding','UTF-8','-cp',classpath,'-d',tmp,*paths],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
  compile(paths);cmd=['java','-cp',classpath,'com.yourname.radaraddon.crew.'+classname]
  r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
  service='CrewArmService' if isarm else 'CrewIrService';key=P+'crew/'+service+'.java';original=files[key]
  muts=[('if(!live(old))','if(old.vehicle==vehicle)')] if isarm else [('if(!live(s)) { publish(s,false);it.remove(); }','if(s.operator.equals(p.getUUID())) { publish(s,false);it.remove(); }'),('s.view==null?Long.MIN_VALUE:s.view.tick','0L')]
  muts.append(('if(!CrewGun.primarySensor(s.level,s.vehicle,s.epoch,s.mount.position()))return;',''))
  for old,new in muts:
   assert old in original;f=out/key;f.write_text(original.replace(old,new,1),encoding='utf-8');compile([str(f)]);r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8')
   assert r.returncode and 'AssertionError' in r.stderr,(mode,old,r.stdout,r.stderr)
   print('KILLED',mode,old);f.write_text(original,encoding='utf-8');compile([str(f)])

if __name__=='__main__':
 run('IR');run('ARM')
