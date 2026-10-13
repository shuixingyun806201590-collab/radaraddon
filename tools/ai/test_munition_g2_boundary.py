"""Actual G2 observation and codec with controlled world/NBT doubles."""
from pathlib import Path
import tempfile
import subprocess
from test_munition_runtime import STUBS
from test_munition_client_fx import java_tools

S={k:v for k,v in STUBS.items() if k.startswith('net/') or k.endswith(('/BombtansheEntity.java','/RocketstanshewuEntity.java','/DsNdjson.java'))}
P='com/yourname/radaraddon/'
S[P+'BombDropSafe.java']='package com.yourname.radaraddon; public class BombDropSafe {public static boolean suppressed; public static boolean suppressGuidance(net.minecraft.world.entity.Entity e){return suppressed;}}'
S[P+'vs2/VS2ReflectionHelper.java']='package com.yourname.radaraddon.vs2; public class VS2ReflectionHelper {public static boolean live=true;public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return live;}}'
S[P+'guidance/GuidanceAuthority.java']='package com.yourname.radaraddon.guidance;public class GuidanceAuthority{public static boolean blocked;public static boolean shouldSkipBreadHoming(net.minecraft.world.entity.Entity e){return blocked;}}'
S[P+'guidance/JdamGpsSteer.java']='package com.yourname.radaraddon.guidance;public class JdamGpsSteer{public static boolean coordMode(net.minecraft.world.entity.Entity e){return e.getPersistentData().getBoolean("gps");}}'
S[P+'guidance/LaserSpotGuidance.java']='''package com.yourname.radaraddon.guidance;public class LaserSpotGuidance{
 public static final String NBT_MANUAL="manual",NBT_MANUAL_DX="dx",NBT_MANUAL_DY="dy",NBT_MANUAL_DZ="dz";
 public static net.minecraft.world.phys.Vec3 target;public static int queries;
 public static net.minecraft.world.phys.Vec3 resolveLaserPoint(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e){queries++;return target;}}'''
S[P+'munition/runtime/MunitionTypes.java']='''package com.yourname.radaraddon.munition.runtime;
import java.util.*;import com.yourname.radaraddon.flight.*;import com.yourname.radaraddon.bread.entity.*;
public class MunitionTypes {public static final MunitionCatalog CATALOG=new MunitionCatalog(List.of(
 new MunitionDefinition(0,"radaraddon:bomb",BombtansheEntity.class,MunitionProfile.prototypeBomb(),l->new BombtansheEntity(null,l),e->false,24,(l,e,p,t)->{},MunitionVisualStyle.NONE),
 new MunitionDefinition(7,"radaraddon:test_glide",RocketstanshewuEntity.class,MunitionProfile.prototypeGlideBomb(),l->new RocketstanshewuEntity(null,l),e->false,24,(l,e,p,t)->{},MunitionVisualStyle.NONE,GlideBombGuidance::observe)));}'''
H=r'''import com.yourname.radaraddon.flight.*;import com.yourname.radaraddon.munition.runtime.*;import com.yourname.radaraddon.guidance.*;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;import java.util.*;
public class G2BoundaryChecks{
 static int n;static void check(boolean b,String s){if(!b)throw new AssertionError(s);n++;}
 public static void main(String[] args){
  var level=new ServerLevel();var bomb=new Entity(level);var state=MunitionProfile.prototypeGlideBomb().initialState();state.elapsedSeconds=2;
  bomb.setDeltaMovement(1,2,3);var before=bomb.velocity;var cmd=new FlightCommand();var tag=bomb.getPersistentData();
  tag.putBoolean("gps",true);tag.putDouble("target_x",4);tag.putDouble("target_y",5);tag.putDouble("target_z",6);
  GlideBombGuidance.observe(level,bomb,state,cmd);check(cmd.guidance.active&&cmd.guidance.x==4&&cmd.guidance.fieldOfViewRad==Math.PI/2,"GPS point and cone");
  LaserSpotGuidance.target=new Vec3(7,8,9);GlideBombGuidance.observe(level,bomb,state,cmd);check(cmd.guidance.x==7&&cmd.guidance.expiresAtSeconds==2.25,"laser priority bounded age");
  tag.putBoolean("manual",true);tag.putDouble("dx",1);GlideBombGuidance.observe(level,bomb,state,cmd);check(cmd.guidance.active&&cmd.guidance.directionOnly&&cmd.guidance.x==1,"manual priority");
  tag.putDouble("dx",0);GlideBombGuidance.observe(level,bomb,state,cmd);check(!cmd.guidance.active,"invalid manual no fallback");
  tag.putBoolean("manual",false);LaserSpotGuidance.target=null;GuidanceAuthority.blocked=true;GlideBombGuidance.observe(level,bomb,state,cmd);check(!cmd.guidance.active,"authority respected");GuidanceAuthority.blocked=false;
  com.yourname.radaraddon.BombDropSafe.suppressed=true;int queries=LaserSpotGuidance.queries;GlideBombGuidance.observe(level,bomb,state,cmd);check(!cmd.guidance.active&&LaserSpotGuidance.queries==queries,"release guard before queries");com.yourname.radaraddon.BombDropSafe.suppressed=false;
  com.yourname.radaraddon.vs2.VS2ReflectionHelper.live=false;GlideBombGuidance.observe(level,bomb,state,cmd);check(!cmd.guidance.active&&LaserSpotGuidance.queries==queries,"FakeLevel guard");com.yourname.radaraddon.vs2.VS2ReflectionHelper.live=true;
  tag.putDouble("target_y",Double.NaN);GlideBombGuidance.observe(level,bomb,state,cmd);check(!cmd.guidance.active,"bad target cleared");
  check(bomb.velocity==before&&!bomb.noGravity&&state.velocityX==0&&state.elapsedSeconds==2,"observation never mutates physics");
  var rec=new MunitionRecord(UUID.randomUUID(),7);rec.state.surfaceX=.2;rec.state.surfaceY=-.1;rec.state.elapsedSeconds=3;
  rec.command.guidance.set(2,3,4,false,Math.PI,99);var saved=MunitionCodec.save(rec);var loaded=MunitionCodec.load(saved);
  check(loaded!=null&&loaded.state.surfaceX==.2&&loaded.state.surfaceY==-.1&&loaded.state.elapsedSeconds==3,"nonzero actuator save/load");check(!loaded.command.guidance.active&&!loaded.guidanceObserved,"fresh observation after restart");
  var bad=saved.copy();bad.putInt("controlStateVersion",99);check(MunitionCodec.load(bad)==null,"unknown state version");
  bad=saved.copy();bad.remove("surfaceY");check(MunitionCodec.load(bad)==null,"partial control state");bad=saved.copy();bad.putDouble("surfaceX",1);check(MunitionCodec.load(bad)==null,"excess deflection");
  bad=saved.copy();bad.putDouble("surfaceZ",.1);check(MunitionCodec.load(bad)==null,"disabled axis rejects corrupt state");
  bad=saved.copy();bad.remove("controlStateVersion");check(MunitionCodec.load(bad)==null,"guided state cannot silently reset");
  var old=MunitionCodec.save(new MunitionRecord(UUID.randomUUID(),0));old.remove("controlStateVersion");old.remove("surfaceX");old.remove("surfaceY");old.remove("surfaceZ");check(MunitionCodec.load(old)!=null,"legacy unguided compatible");
  check(rec.profile.initialFuelMassKg==0&&rec.profile.stageCount()==0&&rec.profile.maxControlForce==0,"unpowered glide profile");
  System.out.println("PASS "+n+" G2 observation/storage checks; Minecraft boundaries doubled");
 }
}'''

def main():
    root=Path(__file__).resolve().parents[2]/'src/main/java/com/yourname/radaraddon'
    names=('MunitionProfile','MunitionState','FlightCommand','FlightGuidance','ControlSurfaceProfile','FlightMassCenters','FlightAssemblyInput','FlightAssemblyModule','FlightAssemblyEngine','EnvironmentSnapshot','FlightStepResult','FlightScratch')
    files=[root/'flight'/f'{n}.java' for n in names]
    files += [root/'munition/runtime'/f'{n}.java' for n in ('MunitionRecord','MunitionHandle','MunitionCodec','MunitionDefinition','MunitionCatalog','MunitionImpactHandler','MunitionVisualStyle','MunitionGuidanceAdapter','MunitionProfileSource','MunitionContact','MunitionContactState','MunitionContactDecision','MunitionContactHandler','GlideBombGuidance')]
    S.setdefault('com/yourname/radaraddon/vs2/WorldShipRayHit.java','package com.yourname.radaraddon.vs2; public record WorldShipRayHit(net.minecraft.world.phys.Vec3 location,boolean miss){}')
    javac,java=java_tools()
    with tempfile.TemporaryDirectory(prefix='munition-g2-boundary-') as folder:
        d=Path(folder)
        for k,v in S.items():
            p=d/k;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(v,encoding='utf-8')
        (d/'G2BoundaryChecks.java').write_text(H,encoding='utf-8')
        subprocess.run([javac,'-encoding','UTF-8','-d',str(d/'out'),*map(str,files),*map(str,d.rglob('*.java'))],check=True)
        subprocess.run([java,'-cp',str(d/'out'),'G2BoundaryChecks'],check=True)
if __name__=='__main__':main()
