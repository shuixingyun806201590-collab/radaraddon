"""Exercise production sparse pose sampling without Minecraft/JOML; includes old-frame reproduction."""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon/client/observer/replay'
HARNESS = r'''
import com.yourname.radaraddon.client.observer.replay.*;
import java.util.*;
public class PoseSamplerChecks {
 static int count;
 static void ok(boolean value,String why){count++;if(!value)throw new AssertionError(why);}
 static void near(double a,double b,double eps,String why){ok(Double.isFinite(a)&&Math.abs(a-b)<=eps,why+": "+a+" / "+b);}
 static ReplayVec3 v(double x,double y,double z){return new ReplayVec3(x,y,z);}
 static ReplayPose pose(long id,double x){return new ReplayPose(id,v(x,100,0),v(1,0,0),v(0,1,0),v(0,0,1));}
 static ReplayBody body(long id){return new ReplayBody(id,"ship "+id,10,10,10,3,v(0,0,0),List.of(),false,"");}
 static ReplayFrame f(long time,ReplayPose...poses){return new ReplayFrame(time,List.of(poses),List.of());}
 static ReplayClip clip(List<ReplayFrame> frames){return new ReplayClip(4,"minecraft:overworld",0,"stop",List.of(body(1),body(2)),frames);}
 static double x(ReplayPoseSample sample){return sample.previous().position().x()+(sample.next()==null?0:(sample.next().position().x()-sample.previous().position().x())*sample.fraction());}
 static ReplayClip sparse(){var frames=new ArrayList<ReplayFrame>();for(int t=0;t<=2000;t+=200)frames.add(t%1000==0?f(t,pose(1,t*.04),pose(2,t*.02)):f(t,pose(2,t*.02)));return clip(frames);}
 public static void main(String[] args){
  var sampler=new ReplayPoseSampler();var sparse=sparse();int legacyVisible=0,newVisible=0;
  for(int t=0;t<2000;t+=50){
   // This is the pre-fix ReplayScreen.poses membership rule: bodies only from the floor frame.
   if(sparse.frames().get(sparse.floorFrame(t)).poses().stream().anyMatch(p->p.id()==1))legacyVisible++;
   var values=sampler.sample(sparse,t);if(values.containsKey(1L))newVisible++;
   ok(values.size()==2,"both 1 Hz distant hull and 5 Hz close hull stay visible at "+t);
   near(x(values.get(1L)),t*.04,1e-5,"sparse interpolation follows measured motion");
   near(values.get(1L).speed(),40,1e-8,"sparse speed in metres/second");
   ok(values.keySet().equals(new LinkedHashSet<>(List.of(1L,2L))),"header object membership stable");
   ok(new ArrayList<>(values.keySet()).equals(List.of(1L,2L)),"header order stable regardless of current samples");
  }
  ok(legacyVisible==8&&newVisible==40,"pre-fix sparse object blink reproduced and fixed");
  System.out.println("1 Hz hull / 5 Hz recording, 40 render instants: old visible="+legacyVisible+", new visible="+newVisible);
  var end=sampler.sample(sparse,2000);ok(end.containsKey(1L),"last exact sample exists");
  ok(end.get(1L).next()==null&&Double.isNaN(end.get(1L).speed()),"no fabricated final velocity");
  ok(sampler.sample(sparse,2000.1).isEmpty(),"no extension past recording");
  var gap=clip(List.of(f(0,pose(1,0)),f(200),f(1000),f(2000,pose(1,80))));
  ok(sampler.sample(gap,0).containsKey(1L),"unpaired exact sample is truthful");
  ok(sampler.sample(gap,1).isEmpty()&&sampler.sample(gap,1000).isEmpty(),"long unknown gap not filled");
  var terminal=clip(List.of(f(0,pose(1,0)),f(200),f(1000)));
  ok(sampler.sample(terminal,100).isEmpty(),"body's last observation does not linger until clip end");
  var born=clip(List.of(f(0),f(200),f(1000,pose(1,0)),f(1200,pose(1,8))));
  ok(sampler.sample(born,999).isEmpty(),"not visible before first observation");
  near(x(sampler.sample(born,1100).get(1L)),4,1e-8,"appears after birth with true bracket");
  var jump=clip(List.of(f(0,pose(1,0)),f(200),f(1000,pose(1,513))));
  ok(sampler.sample(jump,500).isEmpty(),"teleport gap not connected");
  ok(sampler.sample(jump,1000).containsKey(1L),"teleport destination exact observation survives");
  var boundary=clip(List.of(f(0,pose(1,0)),f(200),f(1200,pose(1,512))));
  near(x(sampler.sample(boundary,600).get(1L)),256,1e-8,"1200ms/512m inclusive bound");
  var beyond=clip(List.of(f(0,pose(1,0)),f(200),f(1201,pose(1,1))));
  ok(sampler.sample(beyond,600).isEmpty(),"1201ms is unknown");
  // Seeking in both directions, same-frame interpolation, and same-frame clip replacement invalidate correctly.
  near(x(sampler.sample(sparse,1750).get(1L)),70,1e-6,"forward seek");
  near(x(sampler.sample(sparse,250).get(1L)),10,1e-6,"backward seek");int visits=sampler.visits();
  near(x(sampler.sample(sparse,350).get(1L)),14,1e-6,"fraction advances within cached frame");
  ok(sampler.visits()==visits,"cached frame does not rescan");
  var other=clip(List.of(f(0,pose(1,100)),f(200,pose(1,120)),f(1000,pose(1,200))));
  near(x(sampler.sample(other,350).get(1L)),135,1e-6,"another clip at same frame rebuilds");
  ok(sampler.sample(sparse,-1).isEmpty()&&sampler.sample(sparse,Double.NaN).isEmpty()
    &&sampler.sample(sparse,Double.POSITIVE_INFINITY).isEmpty(),"invalid sample time rejected");
  var late=clip(List.of(f(400,pose(1,0)),f(600,pose(1,8))));ok(sampler.sample(late,399).isEmpty(),"clip starts after zero");
  var bad=clip(List.of(f(0,pose(1,Double.NaN)),f(200,pose(1,8))));
  ok(sampler.sample(bad,0).isEmpty()&&sampler.sample(bad,100).isEmpty(),"non-finite previous position rejected");
  var brokenBasis=new ReplayPose(1,v(0,100,0),v(Double.NaN,0,0),v(0,1,0),v(0,0,1));
  ok(sampler.sample(clip(List.of(f(0,brokenBasis),f(200,pose(1,8)))),100).isEmpty(),"non-finite axes rejected");
  var interrupted=clip(List.of(f(0,pose(1,0)),f(200,pose(1,Double.NaN)),f(400,pose(1,16))));
  ok(sampler.sample(interrupted,100).isEmpty(),"does not skip corrupt next observation to invent continuity");
  var far=clip(List.of(f(0,pose(1,28000000.125)),f(1000,pose(1,28000000.375))));
  near(x(sampler.sample(far,500).get(1L)),28000000.25,1e-9,"double precision for shipyard-scale world coordinates");
  ok(sampler.sample(clip(List.of()),0).isEmpty(),"empty recording");
  var frames=new ArrayList<ReplayFrame>();for(int t=0;t<200;t++)frames.add(t==0||t==199?f(t,pose(1,t)):f(t));
  ok(sampler.sample(clip(frames),100).isEmpty(),"explicit frame budget refuses pathological rate rather than whole clip scan");
  List<ReplayPose> excessive=new ArrayList<>();for(int i=0;i<20000;i++)excessive.add(pose(1000+i,i));
  var oversized=clip(List.of(new ReplayFrame(0,excessive,List.of()),f(200,pose(1,0))));
  ok(sampler.sample(oversized,0).isEmpty()&&sampler.visits()<=ReplayPoseSampler.MAX_VISITS,"hard pose visit budget even for non-decoder input");
  try{sampler.sample(sparse,400).clear();throw new AssertionError("mutable result");}catch(UnsupportedOperationException expected){count++;}
  System.out.println("PASS "+count+" sparse pose production checks");
 }
}
'''

SOURCES = ['ReplayVec3', 'ReplayPose', 'ReplayPoseSample', 'ReplayPoseSampler', 'ReplayClip',
           'ReplayBody', 'ReplayBlock', 'ReplayFrame', 'ReplayProjectile', 'ReplayVanish', 'ReplayLimits']


def main():
    home = Path(os.environ.get('JAVA_HOME', 'C:/Program Files/BellSoft/LibericaJDK-17'))
    javac = str(home/'bin/javac.exe') if (home/'bin/javac.exe').is_file() else shutil.which('javac')
    java = str(home/'bin/java.exe') if (home/'bin/java.exe').is_file() else shutil.which('java')
    with tempfile.TemporaryDirectory(prefix='replay-sampling-') as tmp:
        p = Path(tmp)
        harness = p/'PoseSamplerChecks.java'
        harness.write_text(HARNESS, encoding='utf-8')
        subprocess.run([javac, '--release', '17', '-encoding', 'UTF-8', '-d', tmp,
                        str(SRC.parents[2]/'observer/ReplayCombatEvent.java'), *[str(SRC/(name+'.java')) for name in SOURCES], str(harness)], check=True)
        subprocess.run([java, '-cp', tmp, 'PoseSamplerChecks'], check=True)
        production = (SRC/'ReplayPoseSampler.java').read_text(encoding='utf-8')
        mutations = {
            'bridge unknown 2-second gap': [('MAX_GAP_MILLIS = 1200', 'MAX_GAP_MILLIS = 2000')],
            'join teleport': [('MAX_STEP = 512', 'MAX_STEP = 1024')],
            'hold terminal hull forever': [
                ('if (span.next() == null && timeMillis != span.fromMillis()) continue;', ''),
                ('if (timeMillis < span.fromMillis() || timeMillis > span.toMillis()) continue;',
                 'if (timeMillis < span.fromMillis()) continue;')],
            'old floor-frame membership': [('i >= 0 && frame - i < MAX_FRAMES_EACH_SIDE',
                                           'i == frame && frame - i < MAX_FRAMES_EACH_SIDE')],
            'unbounded frame search': [('MAX_FRAMES_EACH_SIDE = 32', 'MAX_FRAMES_EACH_SIDE = 6001')],
        }
        mutated = p/'mutation/ReplayPoseSampler.java'
        mutated.parent.mkdir()
        for name, replacements in mutations.items():
            source = production
            for before, after in replacements:
                if before not in source:
                    raise AssertionError('stale mutation: '+name)
                source = source.replace(before, after)
            mutated.write_text(source, encoding='utf-8')
            subprocess.run([javac, '--release', '17', '-encoding', 'UTF-8', '-cp', tmp,
                            '-d', tmp, str(mutated)], check=True)
            result = subprocess.run([java, '-cp', tmp, 'PoseSamplerChecks'], capture_output=True, text=True)
            if result.returncode == 0 or 'AssertionError' not in result.stderr:
                raise AssertionError('mutation survived or failed outside test: '+name+'\n'+result.stderr)
            reason = next(line for line in result.stderr.splitlines() if 'AssertionError' in line)
            print('PASS mutation '+name+': '+reason.split('AssertionError: ', 1)[-1])
        print('PASS 5/5 sparse pose mutations rejected')


if __name__ == '__main__':
    main()
