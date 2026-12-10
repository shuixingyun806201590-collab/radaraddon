#!/usr/bin/env python3
"""Exercise the real picture method and target class; world/observation lookup are explicit fixtures."""
from pathlib import Path
import tempfile
import hud_render_probe as hud
from contact_adapter_probe import java_block
from track_probe import compile_probe, run

HARNESS = r'''
import java.util.*;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
public class WingmanPictureProbe {
 static final int MAX_CONTACTS=32;
 // Only the boundaries called by picture are fixtures. The method itself is copied unchanged below.
 static class AirborneRadarBlockEntity {
  List<AirborneRadarTarget> targets=new ArrayList<>();
  List<AirborneRadarTarget> getSearchResults(){return targets;}
 }
 static class LoyalWingmanEntity {Vec3 position(){return Vec3.ZERO;}}
 static class Observation {
  long targetId=7,reliableTick=1,measurementTick=10;
  double x=100,y=200,z=0,vx=1,vy=0,vz=0,echoMargin=5;
  boolean jammed,friend;
  int ageTicks,observationAgeTicks,revisitTicks=20,captureState=0;
  float sampleQuality=1,quality=1,captureProgress=0,positionErrorMeters=1,velocityErrorMps=1;
  boolean fresh(){return ageTicks==0;}
 }
 static AirborneRadarBlockEntity radar=new AirborneRadarBlockEntity();
 static Observation observed=new Observation();
 static AirborneRadarBlockEntity radarOn(LoyalWingmanEntity wm){return radar;}
 static Observation observation(LoyalWingmanEntity wm,long id){return observed;}
 __PICTURE__
 static int checks;
 static void check(boolean ok,String name){checks++;if(!ok)throw new AssertionError(name);}
 public static void main(String[] args){
  var wm=new LoyalWingmanEntity();
  for(int domain=1;domain<=2;domain++)for(int size=1;size<=3;size++)for(boolean memory:new boolean[]{false,true}){
   radar.targets=List.of(new AirborneRadarTarget(7,new Vec3(999,999,999),Vec3.ZERO,999,false,false).withClassification(domain,size));
   observed.jammed=memory;observed.ageTicks=memory?25:0;
   var target=picture(wm).get(0);
   check(target.targetDomain==domain,"picture domain retained "+domain);
   check(target.sizeClass==size,"picture size retained "+size);
   check(target.pos().x==100&&target.pos().y==200,"picture uses observation position");
   check(target.jammed()==memory&&target.memoryAge()==observed.ageTicks,"picture observation state retained");
  }
  radar.targets=List.of(new AirborneRadarTarget(7,Vec3.ZERO,Vec3.ZERO,0,false,false));
  var unknown=picture(wm).get(0);check(unknown.targetDomain==0&&unknown.sizeClass==0,"unknown stays unknown");
  observed=null;check(picture(wm).isEmpty(),"no observation produces no contact");
  radar=null;check(picture(wm).isEmpty(),"no radar produces no contact");
  System.out.println("PASS wingman picture: "+checks+" production copy/state checks");
 }
}
'''


def probe(root: Path, source: str, work: Path):
    paths, _, _ = hud.build_sources(root, work)
    method = java_block(source, 'public static List<AirborneRadarTarget> picture(LoyalWingmanEntity wm)')
    out = compile_probe(work, paths, {'WingmanPictureProbe': HARNESS.replace('__PICTURE__', method)})
    return run(['java', '-cp', str(out), 'WingmanPictureProbe'], check=False)


def main():
    root = Path(__file__).resolve().parents[3]
    relative = 'src/main/java/com/yourname/radaraddon/wingman/WingmanSensorTick.java'
    with tempfile.TemporaryDirectory(prefix='wingman-picture-filter-') as td:
        current = probe(root, (root / relative).read_text(encoding='utf-8'), Path(td) / 'current')
        if current.returncode:
            raise RuntimeError(current.stdout + current.stderr)
        print(current.stdout.strip())
        before_source = run(['git', '-C', str(root), 'show', 'c3d3c7a0a:' + relative]).stdout
        before = probe(root, before_source, Path(td) / 'before')
        if before.returncode == 0 or 'picture domain retained' not in before.stderr:
            raise AssertionError('pre-fix picture did not fail the classification assertion: ' + before.stdout + before.stderr)
        print('PASS negative control: c3d3c7a0a picture loses domain and fails the same assertion')
        print('NOT_RUN Forge/live wingman/FCR networking; world and observation lookup are fixtures, picture/target/track quality are production source.')


if __name__ == '__main__':
    main()
