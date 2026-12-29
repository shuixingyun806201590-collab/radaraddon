"""Production stage rules, top-attack schedule and head geometry. Not a Minecraft physics test."""
from pathlib import Path
import tempfile,subprocess,shutil,json,math
from test_fleet_flight import SRC,STUBS
ROOT=SRC.parents[5]
FILES=dict(STUBS)
FILES.update({
 'net/minecraft/server/level/ServerLevel.java':'''package net.minecraft.server.level;import java.util.*;import net.minecraft.world.phys.Vec3;public class ServerLevel{public static class Viewer{public double range;public int smoke,flame;public Viewer(double r){range=r;}public double distanceToSqr(Vec3 p){return range*range;}}public Vec3 expectedCarrier;public List<Viewer> viewers=new ArrayList<>();public List<Viewer> players(){return viewers;}public void sendParticles(Viewer p,String type,boolean force,double x,double y,double z,int n,double a,double b,double c,double speed){if(!force||n!=0||speed!=1)throw new AssertionError("bounded forced plume");if(expectedCarrier!=null&&(a-expectedCarrier.x<.54||Math.abs(b-expectedCarrier.y)>1e-9||Math.abs(c-expectedCarrier.z)>1e-9))throw new AssertionError("side velocity and carrier retained");if(type.equals("smoke"))p.smoke++;else p.flame++;}}''',
 'com/yourname/radaraddon/bread/init/MianbaosModernwarfareModParticleTypes.java':'''package com.yourname.radaraddon.bread.init;public class MianbaosModernwarfareModParticleTypes{public record Type(String get){}public static final Type NEWSMOKE_2=new Type("smoke"),ROCKETMISSILETRAIL_3=new Type("flame");}''',
 'com/yourname/radaraddon/fleet/FleetRegistry.java':'''package com.yourname.radaraddon.fleet;public class FleetRegistry{public record Type(String get){}public static final Type JET_SMOKE=new Type("smoke"),JET_FLAME=new Type("flame");}''',
 'net/minecraft/client/model/geom/PartPose.java':'''package net.minecraft.client.model.geom;public record PartPose(float x,float y,float z,float ry){public static final PartPose ZERO=new PartPose(0,0,0,0);public static PartPose offset(float x,float y,float z){return new PartPose(x,y,z,0);}public static PartPose rotation(float x,float y,float z){return new PartPose(0,0,0,y);}}''',
 'net/minecraft/client/model/geom/builders/CubeListBuilder.java':'''package net.minecraft.client.model.geom.builders;import java.util.*;public class CubeListBuilder{public List<float[]> cubes=new ArrayList<>();int u,v;public static CubeListBuilder create(){return new CubeListBuilder();}public CubeListBuilder texOffs(int u,int v){this.u=u;this.v=v;return this;}public CubeListBuilder addBox(float x,float y,float z,float a,float b,float c){cubes.add(new float[]{x,y,z,a,b,c,u,v});return this;}}''',
 'net/minecraft/client/model/geom/builders/PartDefinition.java':'''package net.minecraft.client.model.geom.builders;import java.util.*;import net.minecraft.client.model.geom.PartPose;public class PartDefinition{public Map<String,PartDefinition> children=new LinkedHashMap<>();public CubeListBuilder cubes;public PartPose pose;public PartDefinition(){this(CubeListBuilder.create(),PartPose.ZERO);}public PartDefinition(CubeListBuilder c,PartPose p){cubes=c;pose=p;}public PartDefinition addOrReplaceChild(String n,CubeListBuilder c,PartPose p){var child=new PartDefinition(c,p);children.put(n,child);return child;}}''',
})
HARNESS='''import com.yourname.radaraddon.fleet.*;import com.yourname.radaraddon.fleet.client.FleetOniksHead;import net.minecraft.client.model.geom.builders.*;
public class StageProbe {
 static int checks;static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 public static void main(String[] args)throws Exception{
  for(FleetRound r:FleetRound.values())for(boolean vertical:new boolean[]{true,false}){
   int flags=0,events=0;
   for(int age=0;age<1000;age++){int due=FleetStageRules.due(r,age,vertical,flags);if(due!=0){events++;flags|=due;}
    check(FleetStageRules.due(r,age,vertical,flags)==0,"no repeated stage after saved flag");
    if(r==FleetRound.ONIKS&&(flags&2)!=0)check(FleetStageRules.jet(age,vertical,flags)==0,"no exhaust after head separation");
   }
   check(events==((r==FleetRound.ONIKS||r==FleetRound.TERMIT||r==FleetRound.SM6)?1:0),"one event per detachable round");
  }
  check(FleetStageRules.due(FleetRound.TERMIT,55,false,0)==1,"failed add can retry");
  check(FleetStageRules.jet(20,true,0)==1&&FleetStageRules.jet(45,true,0)==-1,"two visual jet phases");
  check(FleetStageRules.jet(8,false,0)==1&&FleetStageRules.jet(18,false,0)==0,"inclined short pulse before separation");
  for(int d:new int[]{0,40,64,128,256,383})check(FleetStageRules.visible(d*d),"small debris visible at missile distances");
  check(!FleetStageRules.visible(384*384),"bounded view range");
  var level=new net.minecraft.server.level.ServerLevel();
  for(int d:new int[]{40,128,300,384,500})level.viewers.add(new net.minecraft.server.level.ServerLevel.Viewer(d));
  FleetStagePlume.emit(level,new net.minecraft.world.phys.Vec3(0,0,0),new net.minecraft.world.phys.Vec3(1,0,0),false);
  for(var v:level.viewers)check(v.smoke==(v.range<384?7:0)&&v.flame==(v.range<384?3:0),"production plume range and bounded samples");
  FleetStagePlume.emit(level,new net.minecraft.world.phys.Vec3(0,0,0),new net.minecraft.world.phys.Vec3(0,1,0),true);
  for(var v:level.viewers)check(v.smoke==(v.range<384?10:0)&&v.flame==(v.range<384?6:0),"production residue range and budget");
  level.expectedCarrier=new net.minecraft.world.phys.Vec3(0,1,6);FleetStagePlume.emit(level,net.minecraft.world.phys.Vec3.ZERO,new net.minecraft.world.phys.Vec3(1,0,0),level.expectedCarrier,false);
  check(SpikeAttackPath.height(299,true)==0&&SpikeAttackPath.height(500,true)==70,"far-only early top attack");
  for(int i=0;i<2400;i++)check(SpikeAttackPath.offset(120,i,true)>=0&&SpikeAttackPath.offset(120,i,true)<=120,"bounded offset");
  check(SpikeAttackPath.offset(95,90,false)==0&&SpikeAttackPath.offset(95,280,false)==95,"original slow round");
  check(SpikeAttackPath.height(800,true)==80&&SpikeAttackPath.offset(80,110,true)==0&&SpikeAttackPath.offset(80,300,true)==80,"terminal blend endpoints");
  var profile=com.yourname.radaraddon.destruction.WarheadDestructionProfile.he(FleetRound.SPIKE.power);
  check(profile.radius()==4.800000000000001&&FleetRound.SPIKE.power*2==6,"compact blast envelope");
  var root=new PartDefinition();FleetOniksHead.add(root);var head=root.children.get("launch_head");
  check(head!=null&&head.pose.y()==-41.5f&&head.children.size()==6,"root and four ports");
  var json=new StringBuilder("[");int count=0;
  for(var part:head.children.values())for(float[] box:part.cubes.cubes){
   check(box[3]>0&&box[4]>0&&box[5]>0,"positive cube size");if(count++>0)json.append(',');json.append('[');
   for(int i=0;i<8;i++){if(i>0)json.append(',');json.append(box[i]);}json.append(',').append(part.pose.ry()).append(']');
  }
  json.append(']');java.nio.file.Files.writeString(java.nio.file.Path.of(args[0]),json);
  check(count==40,"shell and nozzle cubes");System.out.println("PASS "+checks+" stage/lifecycle/path/envelope/geometry checks");
 }
}'''
def main():
 root=Path(__file__).resolve().parents[2];out=root/'build/oniks-head-geometry.json';out.parent.mkdir(exist_ok=True)
 with tempfile.TemporaryDirectory(prefix='fleet-stage-') as tmp:
  files=[SRC/n for n in ['fleet/FleetRound.java','fleet/FleetRackKinds.java','fleet/S25OPhysics.java','MissileFlightProfile.java','flight/FlightAeroCoeff.java','fleet/FleetStageRules.java','fleet/FleetStagePlume.java','fleet/SpikeAttackPath.java','fleet/client/FleetOniksHead.java','destruction/WarheadDestructionProfile.java','destruction/DestructionSchedule.java']]
  for name,text in FILES.items():
   p=Path(tmp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8');files.append(p)
  p=Path(tmp)/'StageProbe.java';p.write_text(HARNESS,encoding='utf-8');files.append(p)
  subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',tmp,*map(str,files)],check=True)
  subprocess.run([shutil.which('java'),'-cp',tmp,'StageProbe',str(out)],check=True)
 from PIL import Image
 for tex in ['oniks','oniks_stowed']:
  im=Image.open(root/f'src/main/resources/assets/radaraddon/textures/fleet/{tex}.png').convert('RGBA')
  for x,y,z,w,h,d,u,v,a in json.loads(out.read_text()):
   for xx in range(int(u),math.ceil(u+2*w+2*d)):
    for yy in range(int(v),math.ceil(v+d+h)):
     assert im.getpixel((xx,yy))[3]==255,(tex,xx,yy)
 print('PASS added head geometry opaque UV footprints on flight/stowed textures')
 for path in ['MissileGuidanceSystem.java','bread/procedures/AgmexplodeProcedure.java']:
  s=(SRC/path).read_text(encoding='utf-8');assert 'SpikeWarhead.explode' in s
 s=(SRC/'fleet/SpikeWarhead.java').read_text();assert s.count('WeaponDestruction.withEntityDamage')==1 and 'WeaponSpectacle.SMALL,POWER' in s and 'LittleBombexplodeProcedure' not in s
 s=(SRC/'fleet/FleetCapEntity.java').read_text();assert 'shouldRenderAtSqrDistance(double distance){return FleetStageRules.visible(distance);}' in s
 print('PASS shared compact damage with little-bomb presentation; debris render-range wiring')
if __name__=='__main__':main()
