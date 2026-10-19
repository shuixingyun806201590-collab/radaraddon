"""Actual AcmPilot/brain/queue/event entry regression; world sensors and racks are fixtures.

Two equal ready aircraft sample immediate RWR warnings caused by real adapter launch callbacks.
The immediate-fire mutant must fail. This is not a Minecraft/VS flight test.
"""
import pathlib
import subprocess
import tempfile
import test_acm_train as t

BASE = 'com/yourname/radaraddon/'


def tree(immediate=False):
    files = t.tree()
    files.pop('AcmTrainHarness.java')
    def stub(path, body):
        package, name = path.rsplit('/', 1)
        files[path+'.java'] = 'package '+package.replace('/', '.')+';\n'+body
    for n in ('AcmPilot', 'AcmLaunchQueue', 'AcmLaunchRequest', 'AcmLaunchEvents'):
        files[BASE+'ai/acm/'+n+'.java'] = (t.ACM/(n+'.java')).read_text(encoding='utf-8')
    if immediate:
        key = BASE+'ai/acm/AcmLaunchQueue.java'
        files[key] = files[key].replace('Map<Object, AcmLaunchRequest> pending = levels.computeIfAbsent',
            'if (tick >= 0) { commit.run(); return; }\n        Map<Object, AcmLaunchRequest> pending = levels.computeIfAbsent')
    key = 'net/minecraft/server/level/ServerLevel.java'
    files[key] = files[key].replace('private final MinecraftServer server;', 'public long now=1000; public boolean live=true; public long getGameTime(){return now;} private final MinecraftServer server;')
    stub('net/minecraft/core/BlockPos', 'public record BlockPos(int id) {}')
    stub('net/minecraft/world/phys/Vec3', 'public class Vec3 {public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}}')
    stub('org/apache/logging/log4j/Logger', 'public class Logger {public void info(String s,Object... a){} public void warn(String s,Object... a){}}')
    stub('org/apache/logging/log4j/LogManager', 'public class LogManager {public static Logger getLogger(String s){return new Logger();}}')
    stub('net/minecraftforge/eventbus/api/EventPriority', 'public enum EventPriority {HIGH,NORMAL}')
    stub('net/minecraftforge/eventbus/api/SubscribeEvent', 'import java.lang.annotation.*; @Retention(RetentionPolicy.RUNTIME) public @interface SubscribeEvent {EventPriority priority() default EventPriority.NORMAL;}')
    stub('net/minecraftforge/fml/common/Mod', 'public @interface Mod {public @interface EventBusSubscriber {String modid(); Bus bus(); enum Bus {FORGE}}}')
    stub('net/minecraftforge/event/TickEvent', 'public class TickEvent {public enum Phase{START,END} public static class LevelTickEvent {public Phase phase;public Object level;public LevelTickEvent(Object l,Phase p){level=l;phase=p;}}}')
    stub('net/minecraftforge/event/level/LevelEvent', 'public class LevelEvent {public static class Unload {Object level;public Unload(Object l){level=l;}public Object getLevel(){return level;}}}')
    stub('net/minecraftforge/event/server/ServerStoppingEvent', 'public class ServerStoppingEvent {}')
    stub(BASE+'vs2/VS2ReflectionHelper', '''import net.minecraft.world.phys.Vec3; public class VS2ReflectionHelper {
      public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return l.live;}
      public static Vec3 getShipNose(Object s){return new Vec3(((Number)s).longValue()==1?1:-1,0,0);}
      public static Vec3 getShipForward(Object s){return getShipNose(s);}}''')
    stub(BASE+'vs2/VsShipCache', 'public class VsShipCache {public static net.minecraft.world.phys.Vec3 getRadarWorldPos(Object l,net.minecraft.core.BlockPos p){return new net.minecraft.world.phys.Vec3(p.id()==1?0:2000,300,0);}}')
    stub(BASE+'ai/AiAltitude', 'public class AiAltitude {public static double floorAhead(Object l,double... a){return 60;}}')
    stub(BASE+'ai/TacticalWing', 'public class TacticalWing {public static long team(Object l,long id){return id;} public static String world(Object l){return "fixture";}}')
    stub(BASE+'deadlystrike/DsProgram', 'public class DsProgram {}')
    stub(BASE+'deadlystrike/DsGraphProgram', 'public class DsGraphProgram extends DsProgram {public static float knobOf(DsProgram p,int k,float d){return d;}}')
    stub(BASE+'deadlystrike/DsNodeKind', 'public class DsNodeKind {public static final int CFG_YAW_RATE=1,CFG_PITCH_RATE=2;}')
    stub(BASE+'deadlystrike/DsHooks', 'public class DsHooks {public static DsProgram programOf(long id){return null;}}')
    stub(BASE+'deadlystrike/DsTaovTuneApply', 'public class DsTaovTuneApply {public static double[] readTurnOmega(Object l,long id){return new double[]{1,1};} public static void writeTurnOmega(Object l,long id,double a,double b){} public static void apply(Object l,long id,DsGraphProgram p){}}')
    stub(BASE+'bench/BenchAcmGate', 'public class BenchAcmGate {public static boolean hold;public static boolean holdWeapons(long id){return hold;}}')
    stub(BASE+'ai/acm/AcmSpecs', 'public class AcmSpecs {public static AcmMissileSpec[] all(){AcmMissileSpec[] s=new AcmMissileSpec[AcmKinds.COUNT];for(int i=0;i<s.length;i++)s[i]=AcmMissileSpec.defaults(i);return s;}}')
    stub(BASE+'ai/acm/AcmRacks', '''public class AcmRacks {
      public static int[] shots=new int[3];public static boolean[] warning=new boolean[3]; public static boolean fail;
      public static AcmLoadout loadout(Object l,long id,boolean gun){int[] n=new int[AcmKinds.COUNT];n[AcmKinds.SARH]=2-shots[(int)id];return new AcmLoadout(n,false);}
      public static boolean fire(Object l,long id,int k,long target){if(fail||com.yourname.radaraddon.bench.BenchAcmGate.holdWeapons(id))return false;shots[(int)id]++;warning[(int)target]=true;return true;}
      public static void reset(){shots=new int[3];warning=new boolean[3];fail=false;com.yourname.radaraddon.bench.BenchAcmGate.hold=false;}}''')
    stub(BASE+'ai/acm/AcmRadar', '''public class AcmRadar {public AcmRadar(long seed){} public long tick(Object l,Object p,long id,net.minecraft.world.phys.Vec3 own,net.minecraft.world.phys.Vec3 nose,double speed,AcmPerception out,long now,int tick,long wanted){
      long target=3-id;out.observe(new AcmObservation(target,target==1?0:2000,300,0,target==1?2.5:-2.5,0,0,Double.NaN,Double.NaN,Double.NaN,20,AcmObservation.RADAR,now));return target;}
      public void release(Object l,Object p,long id){}}''')
    stub(BASE+'ai/acm/AcmSense', '''public class AcmSense {
      public static AcmSelf self(Object l,Object ship,net.minecraft.world.phys.Vec3 p,long id,long now,int team,double ground){double dx=id==1?1:-1;return new AcmSelf(p.x,p.y,p.z,2.5*dx,0,0,dx,0,0,2.5,ground,now,id,team);}
      public static void visual(Object l,long id,Object own,double s,AcmPerception p,long n,int t){}
      public static AcmRwr rwr(Object l,long id,Object own,Object vel,long now){return AcmRacks.warning[(int)id]?new AcmRwr(AcmRwr.KIND_FCR,0,0,true,true,false,0,AcmRwr.BAND_UNKNOWN,now):AcmRwr.NONE;}
      public static void missiles(Object l,long id,Object own,AcmThreat threat,long now,int t){}}''')
    files[BASE+'ai/acm/LaunchOrderProbe.java'] = HARNESS
    return files


HARNESS = r'''
package com.yourname.radaraddon.ai.acm;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.*;
public class LaunchOrderProbe {
 static int checks;
 static void ck(boolean b,String m){if(!b)throw new AssertionError(m);checks++;System.out.println("PASS "+m);}
 static void tick(AcmPilot p,ServerLevel l,int id){p.tick(l,new BlockPos(id),(long)id,1,false);}
 static void end(ServerLevel l){AcmLaunchEvents.tick(new TickEvent.LevelTickEvent(l,TickEvent.Phase.END));}
 static AcmPilot[] setup(){AcmLaunchEvents.QUEUE.clear();AcmRacks.reset();AcmGenomes.clearAll();AcmManeuvers.set(null);
   AcmGenomes.assign(1,AcmGenome.defaults(),true);AcmGenomes.assign(2,AcmGenome.defaults(),true);return new AcmPilot[]{new AcmPilot(1),new AcmPilot(2)};}
 public static void main(String[] args)throws Exception {
  // Real perception, brain, pilot callback and Forge event adapter; sensor/rack fixture boundaries.
  for(boolean reverse:new boolean[]{false,true}) {
   ServerLevel l=new MinecraftServer().overworld();AcmPilot[] p=setup();int a=reverse?2:1,b=3-a;
   tick(p[a-1],l,a);tick(p[b-1],l,b);
   ck(AcmRacks.shots[1]+AcmRacks.shots[2]==0,"both decisions precede first launch reverse="+reverse);
   AcmLaunchEvents.tick(new TickEvent.LevelTickEvent(l,TickEvent.Phase.START));
   ck(AcmRacks.shots[1]+AcmRacks.shots[2]==0,"START cannot fire");
   end(l);ck(AcmRacks.shots[1]==1&&AcmRacks.shots[2]==1,"both equal ready pilots fire regardless of iteration order");
   ck(p[0].brain().book().lastLaunch()==l.now&&p[1].brain().book().lastLaunch()==l.now,"successful receipts record both shots at decision tick");
   end(l);ck(AcmRacks.shots[1]==1&&AcmRacks.shots[2]==1,"END drain is exactly once");
   l.now++;tick(p[0],l,1);tick(p[1],l,2);end(l);
   ck(p[0].brain().mode()==AcmBrain.DEFEND&&p[1].brain().mode()==AcmBrain.DEFEND,"existing incoming missiles still cause defense on next tick");
  }
  for(int mode=0;mode<6;mode++) {
   ServerLevel l=new MinecraftServer().overworld();AcmPilot[] p=setup();tick(p[0],l,1);
   if(mode==0)p[0].release(l,new BlockPos(1));
   if(mode==1)AcmLaunchEvents.unload(new LevelEvent.Unload(l));
   if(mode==2)AcmLaunchEvents.stopping(new ServerStoppingEvent());
   if(mode==3)l.now++;
   if(mode==4)AcmRacks.fail=true;
   if(mode==5)com.yourname.radaraddon.bench.BenchAcmGate.hold=true;
   end(l);ck(AcmRacks.shots[1]==0,"release/unload/stop/stale/failure/hold never creates a launch mode="+mode);
   ck(p[0].brain().book().lastLaunch()==Long.MIN_VALUE,"no committed shot without receipt mode="+mode);
  }
  ServerLevel l=new MinecraftServer().overworld();AcmPilot[] p=setup();AcmRacks.warning[2]=true;
  tick(p[1],l,2);end(l);ck(AcmRacks.shots[2]==0&&p[1].brain().mode()==AcmBrain.DEFEND,"pre-existing threat keeps priority; not forced retaliation");
  var method=AcmLaunchEvents.class.getMethod("tick",TickEvent.LevelTickEvent.class);
  ck(method.getAnnotation(SubscribeEvent.class).priority()==EventPriority.HIGH,"launch commit precedes NORMAL bench cleanup");
  AcmLaunchQueue q=new AcmLaunchQueue();Object world=new Object(),other=new Object(),owner=new Object();int[] count={0};
  q.offer(world,owner,7,()->count[0]++);q.offer(world,owner,7,()->count[0]+=10);q.flush(other,7);
  ck(count[0]==0,"world isolation");q.flush(world,7);ck(count[0]==1,"duplicate pilot request fires once");
  Object second=new Object();q.offer(world,owner,8,()->q.cancel(world,second));q.offer(world,second,8,()->count[0]++);q.flush(world,8);
  ck(count[0]==1,"release during commit cancels later pending pilot");
  q.offer(world,owner,9,()->q.unload(world));q.offer(world,second,9,()->count[0]++);q.flush(world,9);
  ck(count[0]==1,"unload during commit cancels remaining requests");
  q.offer(world,owner,10,()->q.clear());q.offer(world,second,10,()->count[0]++);q.flush(world,10);
  ck(count[0]==1,"server stop during commit cancels remaining requests");
  System.out.println("checks passed "+checks);
 }
}
'''


def run(immediate=False):
    with tempfile.TemporaryDirectory() as d:
        root = pathlib.Path(d)
        paths = []
        for name, body in tree(immediate).items():
            path = root/'src'/name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body, encoding='utf-8')
            paths.append(str(path))
        out = root/'out'
        out.mkdir()
        r = subprocess.run([t.tool('javac'), '-encoding', 'UTF-8', '--release', '17', '-d', str(out), *paths], capture_output=True, text=True, timeout=60)
        if r.returncode:
            raise RuntimeError(r.stderr)
        return subprocess.run([t.tool('java'), '-cp', str(out), 'com.yourname.radaraddon.ai.acm.LaunchOrderProbe'], capture_output=True, text=True, timeout=30)


if __name__ == '__main__':
    result = run()
    print(result.stdout, result.stderr)
    if result.returncode:
        raise SystemExit(result.returncode)
    mutant = run(True)
    if mutant.returncode == 0 or 'both decisions precede first launch' not in mutant.stderr:
        raise SystemExit('FAIL immediate-fire counterexample did not fail at intended assertion: '+mutant.stdout+mutant.stderr)
    print('PASS old immediate-fire semantics rejected: '+mutant.stderr.splitlines()[0])
