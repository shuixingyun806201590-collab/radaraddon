"""Execute production track/session/source code, with only Minecraft value/world boundaries doubled."""
from pathlib import Path
import sys, tempfile, subprocess
sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_eo_environment import environment_stubs, PKG, jdk_tools

def main():
    stubs=environment_stubs()
    stubs.pop('com/yourname/radaraddon/eo/EnvironmentProbe.java')
    stubs['net/minecraft/world/phys/Vec3.java']=stubs['net/minecraft/world/phys/Vec3.java'].replace(
        'public double distanceTo(Vec3 b)', 'public double distanceToSqr(Vec3 b){return subtract(b).lengthSqr();} public double distanceTo(Vec3 b)')
    stubs['net/minecraft/server/level/ServerLevel.java']='''package net.minecraft.server.level;
public class ServerLevel {public long tick;public long getGameTime(){return tick;}}'''
    stubs['TrackProbe.java']='''import java.util.*;import com.yourname.radaraddon.eo.*;
import net.minecraft.world.phys.Vec3;import net.minecraft.resources.ResourceLocation;import net.minecraft.server.level.ServerLevel;
public class TrackProbe {
 static int n;static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
 static OpticalObservation obs(OpticalTargetRef r,long t,Vec3 pos){return new OpticalObservation(r,pos,new Vec3(20,0,0),t,OpticalChannel.TV,1,new OpticalVisibilityResult(OpticalVisibility.CLEAR,pos,1,"clear"));}
 public static void main(String[] args){
  var dim=new ResourceLocation("minecraft:overworld");var a=OpticalTargetRef.ship(dim,1,new Vec3(1,1,1));
  var b=OpticalTargetRef.ship(dim,2,new Vec3(1,1,1));var pos=new Vec3(100,50,0);var track=new OpticalTrack();
  ok(!track.acquire(obs(a,0,pos),0),"must dwell");ok(!track.acquire(obs(a,2,pos),2),"still dwell");ok(track.acquire(obs(a,6,pos),6),"same real target acquires");
  ok(track.valid(6),"valid confirmed");track.acquire(null,7);ok(track.target().equals(a),"failed retarget preserves old identity");
  track.acquire(obs(b,8,pos),8);ok(track.target().equals(a),"pending retarget preserves old");
  var hidden=new OpticalObservation(a,new Vec3(999,999,999),new Vec3(1000,1000,1000),8,OpticalChannel.TV,1,new OpticalVisibilityResult(OpticalVisibility.BLOCKED,pos,0,"wall"));
  track.update(hidden,8);ok(track.state(8)==OpticalTrackState.MEMORY,"blocked immediately memory");
  ok(track.estimate(8).equals(new Vec3(102,50,0)),"only last velocity in metres per second used");
  ok(!track.valid(11),"memory cannot launch");ok(track.state(26)==OpticalTrackState.MEMORY,"one second boundary");
  ok(track.estimate(27)==null,"memory expires no hidden coordinate feed");
  track.update(obs(a,28,pos),28);ok(track.valid(28),"observation recovers same reference");
  track.clear();ok(track.target()==null&&track.estimate(28)==null,"unlock cannot resurrect old target");
  ok(!OpticalTrack.usable(obs(a,50,pos),49),"future observation rejected");ok(!OpticalTrack.usable(obs(a,50,pos),56),"stale observation rejected");
  var user=UUID.randomUUID();var other=UUID.randomUUID();var s=new EoControlSession();var old=s.open(user);
  ok(s.accept(user,old,0),"first input");ok(!s.accept(user,old,0),"duplicate denied");ok(!s.accept(user,old,-1),"negative denied");
  ok(!s.accept(other,old,1),"other operator denied");ok(s.accept(user,old,9),"gap permitted");ok(!s.accept(user,old,8),"out of order denied");
  var current=s.open(user);ok(!s.accept(user,old,100),"old session cannot update reopened camera");ok(s.accept(user,current,0),"new session independent");
  ok(s.open(user,current).equals(current)&&!s.accept(user,current,0),"duplicate begin is idempotent");
  ok(s.open(user,old)==null&&!s.accept(user,old,101),"retired begin cannot resurrect consumed intent stream");
  s.close();ok(!s.accept(user,current,100),"close invalidates manual control");
  ok(s.open(user,current)==null,"closed begin cannot replay fire");
  var level=new ServerLevel();var secondLevel=new ServerLevel();var src=UUID.randomUUID();var sameCode=UUID.randomUUID();
  OpticalLaserSources.publish(level,new OpticalLaserSpot(src,1688,2,Vec3.ZERO,pos,a,0,user));
  OpticalLaserSources.publish(level,new OpticalLaserSpot(sameCode,1688,2,Vec3.ZERO,new Vec3(5,5,5),b,0,user));
  ok(OpticalLaserSources.get(level,src,1688).target().equals(a),"same code doesn't replace chosen source");
  ok(OpticalLaserSources.get(level,src,1000)==null,"code is validated");ok(OpticalLaserSources.get(secondLevel,src,1688)==null,"dimension isolation");
  ok(OpticalLaserSources.available(level,1688,3).isEmpty(),"group selection separate");
  OpticalLaserSources.remove(level,src);ok(OpticalLaserSources.get(level,src,1688)==null,"loss never falls back to other emitter");
  level.tick=6;ok(OpticalLaserSources.get(level,sameCode,1688)==null,"stale spot cannot illuminate");
  System.out.println("EO tracking/session/source assertions: "+n+" passed");
 }
}'''
    names=['OpticalChannel','OpticalTargetKind','OpticalTargetRef','OpticalVisibility','OpticalVisibilityResult','OpticalObservation',
           'OpticalTrack','OpticalTrackState','EoControlSession','OpticalLaserSpot','OpticalLaserSources','LaserLockLedger','OpticalTuning']
    javac, runner = jdk_tools()
    with tempfile.TemporaryDirectory(prefix='eo-track-') as tmp:
        work=Path(tmp)
        for name,source in stubs.items():
            p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source,encoding='utf-8')
        files=[str(PKG/(n+'.java')) for n in names]+[str(p) for p in work.rglob('*.java')]
        subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'out'),*files],check=True)
        subprocess.run([runner,'-cp',str(work/'out'),'TrackProbe'],check=True)

if __name__=='__main__':main()
