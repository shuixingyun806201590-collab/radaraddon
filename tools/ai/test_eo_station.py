"""Execute the production station state machine; replace world measurements and transport only."""
from pathlib import Path
import sys, tempfile, subprocess
sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_eo_environment import environment_stubs, PKG, jdk_tools
from test_eo_weapons import S as WEAPON_BOUNDARIES


def main():
    sources = {}
    env = environment_stubs()
    for name in ('net/minecraft/nbt/CompoundTag.java', 'net/minecraft/core/BlockPos.java', 'net/minecraft/world/phys/Vec3.java'):
        sources[name] = WEAPON_BOUNDARIES[name]
    sources['net/minecraft/resources/ResourceLocation.java'] = env['net/minecraft/resources/ResourceLocation.java']

    def stub(path, body):
        package, _ = path.rsplit('/', 1)
        sources[path+'.java'] = 'package '+package.replace('/', '.')+';\n'+body

    base = 'com/yourname/radaraddon/'
    stub(base+'crew/CrewOpticalStations', '''public class CrewOpticalStations {
      public static boolean configurationAllowed(Object level,Object rack,Object pod,Object player){return true;}}''')
    stub('net/minecraft/util/Mth', 'public class Mth {public static int clamp(int n,int lo,int hi){return Math.max(lo,Math.min(hi,n));}}')
    stub('net/minecraft/server/level/ServerLevel', '''public class ServerLevel {
      public static ServerLevel latest;public ServerLevel(){latest=this;}
      public ServerLevel dimension(){return this;}
      public net.minecraft.resources.ResourceLocation location(){return new net.minecraft.resources.ResourceLocation("test:world");}
      public long time;public long getGameTime(){return time;}public ServerLevel getServer(){return this;}
      public ServerLevel getPlayerList(){return this;}public ServerPlayer getPlayer(java.util.UUID id){return null;}
    }''')
    stub('net/minecraft/server/level/ServerPlayer', '''public class ServerPlayer {
      public final java.util.UUID id=java.util.UUID.randomUUID();public final ServerLevel level;
      public ServerPlayer(ServerLevel level){this.level=level;}public java.util.UUID getUUID(){return id;}public ServerLevel serverLevel(){return level;}
      public String lastMessage;public void displayClientMessage(net.minecraft.network.chat.Component c,boolean bar){lastMessage=c.text;}
    }''')
    stub('net/minecraft/network/chat/Component', '''public class Component {public final String text;private Component(String t){text=t;}
      public static Component literal(String t){return new Component(t);}}''')
    stub(base+'airborne/AirborneCrewBus', '''public final class AirborneCrewBus {public static net.minecraft.world.phys.Vec3 lastPoint;
      public static void onPodLasePoint(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,net.minecraft.world.phys.Vec3 v){lastPoint=v;}}''')
    stub('net/minecraft/world/level/block/state/BlockState', 'public class BlockState {public Object getBlock(){return null;}}')
    stub(base+'block/ElectroOpticalPod2Block', 'public class ElectroOpticalPod2Block {}')
    stub(base+'block/entity/LaserTargetingPodBlockEntity', '''import java.util.*;import net.minecraft.core.BlockPos;
      import net.minecraft.world.phys.Vec3;import net.minecraft.server.level.*;import net.minecraft.world.level.block.state.BlockState;
      public class LaserTargetingPodBlockEntity {
        public BlockPos rack=new BlockPos(1,0,0);public Vec3 aim=Vec3.ZERO, look=new Vec3(0,0,1);public boolean laser;
        public int dirty,fires;public float zoom=1;public boolean illuminator=true;public boolean eoCanIlluminate(){return illuminator;}
        public Vec3 eoDirection(float y,float p){return look;}public void setZoom(float z){zoom=z;}public float getZoom(){return zoom;}
        public void setChanged(){dirty++;}public BlockPos eoSelectedRack(){return rack;}public String tryFireSelectedRack(ServerPlayer p){fires++;return "fire";}
        public void setUser(UUID p){}public BlockState getBlockState(){return new BlockState();}public BlockPos getBlockPos(){return new BlockPos(0,0,0);}
        public Vec3 computeLookDir(BlockState s){return look;}public Vec3 eoOrigin(){return origin;}public long eoOwnShipId(){return 0;}
        public Vec3 slewed;public void eoSlewToward(Vec3 d,float rate){slewed=d;}public Vec3 origin=Vec3.ZERO;public Vec3 rackOrigin=Vec3.ZERO;public Vec3 eoRackOrigin(BlockPos r){return rackOrigin;}public Vec3 rackLook=new Vec3(0,0,1);public Vec3 eoRackDirection(BlockPos r){return rackLook;}
        public void eoSetObservation(Vec3 p,double range,long ship,boolean laser){aim=p;this.laser=laser;}public Vec3 getAimPoint(){return aim;}
        public boolean isLasing(){return laser;}public double getAimRange(){return 0;}public void eoPublishObservation(){}
        public boolean eoFireReady(ServerLevel l){return false;}
      }''')
    stub(base+'eo/net/EoIntentPacket', '''public record EoIntentPacket(net.minecraft.core.BlockPos pos,java.util.UUID session,long sequence,EoAction action,
      float yaw,float pitch,float zoom,int mode,int code,int group,java.util.UUID source,net.minecraft.world.phys.Vec3 point){
      public static final int AIM_SLEWING=1;
      public EoIntentPacket(net.minecraft.core.BlockPos pos,java.util.UUID session,long sequence,EoAction action,
        float yaw,float pitch,float zoom,int mode,int code,int group,java.util.UUID source){this(pos,session,sequence,action,yaw,pitch,zoom,mode,code,group,source,null);}}''')
    stub(base+'eo/OpticalTargets', '''public class OpticalTargets {public static net.minecraft.world.phys.Vec3 center;
      public static net.minecraft.world.phys.Vec3 bodyCenter(net.minecraft.server.level.ServerLevel l,OpticalTargetRef t){return center;}}''')
    stub(base+'eo/net/EoStatePacket', 'public class EoStatePacket {public boolean fireReady,laserEnabled;public net.minecraft.world.phys.Vec3 laserHold;public EoStatePacket(Object...args){}}')
    stub(base+'eo/net/EoNetwork', 'public class EoNetwork {public static void send(net.minecraft.server.level.ServerPlayer p,EoStatePacket state){}}')
    stub(base+'eo/EoDiagnostics', 'public class EoDiagnostics {public static void add(net.minecraft.server.level.ServerLevel l,long t){}}')
    stub(base+'eo/OpticalReasons', 'public class OpticalReasons {public static String explain(String s){return s;}}')
    stub(base+'eo/OpticalWeaponService', '''public class OpticalWeaponService {
      public static WeaponSeekerMode mode=WeaponSeekerMode.VISIBLE;
      public static boolean lmurRack(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos r){return false;}
      public static WeaponSeekerMode mode(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos r,Boolean liveLaser){return mode;}
      public static void configure(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos r,WeaponSeekerMode m){mode=m;}
      public static net.minecraft.world.phys.Vec3 savedGpsAim(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos r){return null;}
    }''')
    stub(base+'eo/OpticalVisibilityService', '''import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
      public class OpticalVisibilityService {
        public static final double MAX_RANGE=5000;
        public static boolean blocked,anchorHidden,groundAtCentre,allGround,rackBlocked;public static int calls;public static Vec3 look=new Vec3(0,0,1);
        public static OpticalTargetRef ground=OpticalTargetRef.world(new net.minecraft.resources.ResourceLocation("test:world"),new Vec3(0,-50,100));
        public static OpticalTargetRef other=OpticalTargetRef.ship(new net.minecraft.resources.ResourceLocation("test:world"),1,new Vec3(3,1,98));
        public static OpticalTargetRef target=OpticalTargetRef.ship(new net.minecraft.resources.ResourceLocation("test:world"),1,new Vec3(0,0,100));
        static OpticalObservation result(ServerLevel l,OpticalTargetRef t,OpticalChannel c){calls++;
          return new OpticalObservation(t,t.point(),Vec3.ZERO,l.time,c,1,new OpticalVisibilityResult(blocked?OpticalVisibility.BLOCKED:OpticalVisibility.CLEAR,t.point(),1,"test"));}
        public static OpticalObservation acquire(ServerLevel l,Vec3 o,Vec3 d,double range,OpticalChannel c,long own,OpticalSensorSpec spec,boolean designation){return acquire(l,o,d,range,c,own,spec);}
        public static OpticalObservation acquire(ServerLevel l,Vec3 o,Vec3 d,double range,OpticalChannel c,long own,OpticalSensorSpec spec){
          Vec3 n=d.normalize();boolean centre=n.x*look.x+n.y*look.y+n.z*look.z>1-1e-9;
          if(allGround||(groundAtCentre&&centre))return result(l,ground,c);
          return result(l,anchorHidden?other:target,c);}
        public static OpticalObservation observe(ServerLevel l,Vec3 o,OpticalTargetRef t,OpticalChannel c,long own,OpticalSensorSpec... spec){
          if(rackBlocked&&o.y<-.5&&c==OpticalChannel.TV){calls++;return new OpticalObservation(t,null,Vec3.ZERO,l.time,c,0,new OpticalVisibilityResult(OpticalVisibility.BLOCKED,t.point(),0,"rack line blocked"));}
          if(anchorHidden&&t.point().equals(target.point())){calls++;return new OpticalObservation(t,null,Vec3.ZERO,l.time,c,0,new OpticalVisibilityResult(OpticalVisibility.BLOCKED,t.point(),0,"occluded"));}
          return result(l,t,c);}
      }''')
    sources['StationProbe.java'] = '''import java.util.*;import com.yourname.radaraddon.eo.*;import com.yourname.radaraddon.eo.net.*;
      import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;import com.yourname.radaraddon.airborne.AirborneCrewBus;import net.minecraft.server.level.*;import net.minecraft.core.BlockPos;
      public class StationProbe {
        static int n;static long seq;static ServerLevel l=new ServerLevel();static ServerPlayer p=new ServerPlayer(l);
        static LaserTargetingPodBlockEntity pod=new LaserTargetingPodBlockEntity();static EoStationRuntime r=new EoStationRuntime(pod);
        static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
        static void action(EoAction a){r.intent(p,new EoIntentPacket(pod.getBlockPos(),r.session().id(),seq++,a,0,0,1,0,1688,0,null));}
        static void steps(int count){for(int i=0;i<count;i++){l.time++;r.tick(l);}}
        static void lock(){action(EoAction.TRACK);steps(18);ok(r.launchContext(l.time)!=null,"real dwell enables launch");}
        public static void main(String[] args){
          r.begin(p,UUID.randomUUID());lock();
          pod.illuminator=false;action(EoAction.LASER);steps(2);ok(!pod.isLasing(),"seeker head cannot create a laser transmitter");pod.illuminator=true;
          action(EoAction.TRACK);ok(r.launchContext(l.time)==null,"pending retarget revokes old launch");steps(2);
          ok(r.launchContext(l.time)==null,"pending retarget cannot reissue old imaging permission");steps(16);
          pod.rackLook=new net.minecraft.world.phys.Vec3(1,0,0);steps(2);
          ok(r.launchContext(l.time)!=null&&r.launchContext(l.time).podCue(),"pod track authorizes off-axis launch cue");
          ok(r.weaponState().contains("待捕获"),"off-axis cue is not mislabeled as seeker lock");
          pod.rackLook=new net.minecraft.world.phys.Vec3(0,0,1);steps(10);
          ok(r.launchContext(l.time)!=null&&!r.launchContext(l.time).podCue(),"aligned seeker returns to real independent capture");
          int calls=OpticalVisibilityService.calls;r.tick(l);ok(calls==OpticalVisibilityService.calls,"duplicate tick does not observe twice");
          action(EoAction.UNTRACK);ok(r.launchContext(l.time)==null,"unlock revokes cached launch before next tick");ok(pod.dirty>0,"unlock persisted");
          lock();action(EoAction.CHANNEL);ok(r.launchContext(l.time)==null,"channel change revokes launch");
          steps(8);ok(r.launchContext(l.time)!=null,"new channel re-observed");
          action(EoAction.ACQUIRE_WEAPON);ok(r.launchContext(l.time)==null,"new seeker dwell revokes old ready");steps(8);
          ok(r.launchContext(l.time)!=null,"seeker reacquires");
          pod.rack=new BlockPos(2,0,0);ok(r.launchContext(l.time)==null,"rack switch cannot consume previous weapon context");steps(10);
          ok(r.launchContext(l.time)!=null,"selected rack independently reacquires");
          OpticalVisibilityService.blocked=true;long tGood=l.time-(l.time&1);steps(2);ok(r.launchContext(l.time)==null,"blocked observation revokes launch");
          ok(r.track().state(l.time)==OpticalTrackState.MEMORY,"memory cannot become ready");
          while(l.time<tGood+59)steps(1);
          ok(r.track().state(l.time)==OpticalTrackState.MEMORY,"tick 59 still MEMORY");
          while(l.time<tGood+61)steps(1);
          ok(r.track().state(l.time)==OpticalTrackState.LOST,"tick 61 is LOST");
          r.close();calls=OpticalVisibilityService.calls;steps(8);ok(calls==OpticalVisibilityService.calls,"inactive lost station does not rescan forever");
          OpticalVisibilityService.blocked=false;r.begin(p,UUID.randomUUID());seq=0;lock();
          r.close();ok(r.launchContext(l.time)==null,"closing session retires operator launch");
          p=new ServerPlayer(l);r.begin(p,UUID.randomUUID());seq=0;ok(r.launchContext(l.time)==null,"new operator never inherits old contract");lock();
          action(EoAction.RECENTER);ok(r.launchContext(l.time)==null,"recenter cannot launch old track");
          // GPS from the pod: no track and no ground point -> refused; tracked point -> stored and pushed to the WSO seat.
          AirborneCrewBus.lastPoint=null;action(EoAction.DESIGNATE_GPS);
          ok(AirborneCrewBus.lastPoint==null&&p.lastMessage==null,"no ground point, no GPS");
          lock();action(EoAction.DESIGNATE_GPS);
          ok(AirborneCrewBus.lastPoint!=null&&p.lastMessage!=null&&p.lastMessage.contains("GPS"),"tracked point becomes GPS");
          // World aim: the held point is turned into a direction from this pod's own optics.
          action(EoAction.UNTRACK);pod.origin=new net.minecraft.world.phys.Vec3(10,20,30);
          r.intent(p,new EoIntentPacket(pod.getBlockPos(),r.session().id(),seq++,EoAction.AIM_WORLD,0,0,1,0,1688,0,null,new net.minecraft.world.phys.Vec3(100,20,30)));
          steps(1);ok(pod.slewed!=null&&pod.slewed.x>.999,"sight point becomes a direction from the server's optics");
          r.intent(p,new EoIntentPacket(pod.getBlockPos(),r.session().id(),seq++,EoAction.AIM_WORLD,90,0,1,0,1688,0,null,null));
          steps(1);ok(pod.slewed.x<-.999,"without a point the world look angles are used");
          pod.origin=net.minecraft.world.phys.Vec3.ZERO;
          // Tracking: the gimbal follows its own track unless the operator is slewing.
          lock();r.intent(p,new EoIntentPacket(pod.getBlockPos(),r.session().id(),seq++,EoAction.AIM_WORLD,90,0,1,0,1688,0,null,null));
          steps(1);ok(pod.slewed.z>.99,"track drives the gimbal, a follow-up aim does not");
          r.intent(p,new EoIntentPacket(pod.getBlockPos(),r.session().id(),seq++,EoAction.AIM_WORLD,90,0,1,EoIntentPacket.AIM_SLEWING,1688,0,null,null));
          steps(1);ok(pod.slewed.x<-.999,"slewing operator owns the gimbal");
          // Gate: ground under the cross, a ship just beside it -> the ship is captured.
          action(EoAction.UNTRACK);OpticalVisibilityService.groundAtCentre=true;OpticalVisibilityService.allGround=true;
          int gateCalls=OpticalVisibilityService.calls;action(EoAction.TRACK);int waited=0;
          while(OpticalVisibilityService.calls==gateCalls&&waited++<8)steps(1);
          ok(OpticalVisibilityService.calls-gateCalls==17,"capture gate is 1+8x2 rays");
          OpticalVisibilityService.allGround=false;action(EoAction.UNTRACK);steps(3);action(EoAction.TRACK);steps(6);
          ok(r.track().target()!=null&&r.track().target().kind()==OpticalTargetKind.SHIP,"capture gate takes the ship next to the cross");
          ok(r.track().valid(l.time),"captured in a few ticks, no repeated F");
          OpticalVisibilityService.groundAtCentre=false;
          action(EoAction.UNTRACK);steps(3);int firstCalls=OpticalVisibilityService.calls;action(EoAction.TRACK);waited=0;
          while(OpticalVisibilityService.calls==firstCalls&&waited++<8)steps(1);
          ok(r.track().state(l.time)==OpticalTrackState.ACQUIRING,"first observation is not yet confirmed");
          int secondCalls=OpticalVisibilityService.calls;waited=0;
          while(OpticalVisibilityService.calls==secondCalls&&waited++<8)steps(1);
          ok(r.track().valid(l.time),"confirmed on the second observation, not the first");
          // Re-anchor: the tracked hull point turns away, another part of the same ship is in sight.
          action(EoAction.UNTRACK);steps(3);lock();OpticalVisibilityService.anchorHidden=true;OpticalTargets.center=new net.minecraft.world.phys.Vec3(0,0,100);steps(4);
          ok(r.track().valid(l.time),"same ship keeps the track through a turn");
          ok(r.track().target().point().equals(OpticalVisibilityService.other.point()),"track moved to the visible hull point");
          OpticalVisibilityService.anchorHidden=false;OpticalTargets.center=null;
          // TV rack (FX-01 B10): a pod lock goes with the round; a rack that cannot see it with TV only gets a cue.
          action(EoAction.UNTRACK);steps(3);OpticalWeaponService.mode=WeaponSeekerMode.TV;steps(2);
          var tv0=r.launchContext(l.time);ok(tv0!=null&&tv0.target()==null&&!tv0.podCue(),"TV without a track is flown by hand");
          lock();var tv1=r.launchContext(l.time);
          ok(tv1!=null&&tv1.target()!=null&&!tv1.podCue()&&r.weaponState().equals("电视锁定可发射"),"TV with a clear rack line carries the target");
          pod.rackOrigin=new net.minecraft.world.phys.Vec3(0,-1,0);OpticalVisibilityService.rackBlocked=true;steps(2);
          var tv2=r.launchContext(l.time);
          ok(tv2!=null&&tv2.target()!=null&&tv2.podCue()&&r.weaponState().contains("待捕获"),"in the rack's field but rack TV blocked: pod cue, not a seeker lock");
          ok(r.track().valid(l.time),"the pod's own track is unaffected by the rack's line");
          OpticalVisibilityService.rackBlocked=false;pod.rackLook=new net.minecraft.world.phys.Vec3(1,0,0);steps(2);
          var tv3=r.launchContext(l.time);ok(tv3!=null&&tv3.target()!=null&&tv3.podCue(),"off-axis TV lock is a cue");
          action(EoAction.TRACK);steps(2);
          ok(r.launchContext(l.time)!=null&&r.launchContext(l.time).target()==null,"capturing a new target never ships the old one");
          pod.rackLook=new net.minecraft.world.phys.Vec3(0,0,1);pod.rackOrigin=net.minecraft.world.phys.Vec3.ZERO;OpticalWeaponService.mode=WeaponSeekerMode.VISIBLE;
          steps(20);
          var saved=new net.minecraft.nbt.CompoundTag();r.save(saved);var resumed=new EoStationRuntime(pod);resumed.load(saved);
          ok(resumed.launchContext(l.time)==null&&!resumed.hasSession(),"restart restores no transient authority");
          System.out.println("EO production station assertions: "+n+" passed");
        }
      }'''
    names = ['OpticalTargetKind','OpticalTargetRef','OpticalChannel','OpticalVisibility','OpticalVisibilityResult','OpticalObservation',
             'OpticalTrack','OpticalTrackState','EoControlSession','OpticalLaserSpot','OpticalLaserSources','LaserLockLedger','OpticalSensorSpec',
             'OpticalEnvironment','WeaponSeekerMode','WeaponLaunchContext','EoMetrics','EoStationRuntime','net/EoAction',
             'OpticalTuning','OpticalRayBudget']
    javac, runner = jdk_tools()
    # check_runtime.fixtures() reads the definitions above and installs its own
    # laser-link hooks. Supply the same interfaces on the standalone probe only.
    pod = base+'block/entity/LaserTargetingPodBlockEntity.java'
    sources[pod] = sources[pod].replace('public void setUser(UUID p){}', '''
        public static final double MAX_LASE_RANGE=5000;
        public ServerLevel level=ServerLevel.latest;public UUID user;
        public ServerLevel getLevel(){return level;}public boolean isRemoved(){return false;}
        public boolean eoCanUse(ServerPlayer p){return p.serverLevel()==level;}
        public boolean eoCanAimAt(Vec3 p){return true;}
        public UUID getUser(){return user;}public void setUser(UUID p){user=p;}
        public com.yourname.radaraddon.eo.EoStationRuntime eoLaserDelegate(){return null;}
        public boolean eoHandleLaserLink(ServerPlayer p,com.yourname.radaraddon.eo.net.EoIntentPacket packet){return false;}
    ''')
    with tempfile.TemporaryDirectory(prefix='eo-station-') as temp:
        work=Path(temp)
        for name, source in sources.items():
            path=work/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(source,encoding='utf-8')
        files=[str(PKG/(name+'.java')) for name in names]+[str(p) for p in work.rglob('*.java')]
        subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'out'),*files],check=True)
        subprocess.run([runner,'-cp',str(work/'out'),'StationProbe'],check=True)
    demo_station(sources, names, javac, runner)


def demo_station(sources, names, javac, runner):
    import copy, tempfile, subprocess
    from pathlib import Path as Pth
    runtime = (PKG / 'EoStationRuntime.java').read_text(encoding='utf-8')
    cases = [
        ('worldAim drops point', runtime.replace(
            'if(p.point()!=null&&OpticalTargetRef.finite(p.point())&&origin!=null){',
            'if(false&&p.point()!=null&&OpticalTargetRef.finite(p.point())&&origin!=null){')),
        ('gate 16 rays', runtime.replace('GATE_SPOKES = 8', 'GATE_SPOKES = 4')),
        ('confirm on tick 3', runtime.replace('POD_ACQUIRE_TICKS = 2', 'POD_ACQUIRE_TICKS = 3')),
        ('memory 45 ticks', runtime.replace('POD_MEMORY_TICKS = 60', 'POD_MEMORY_TICKS = 45')),
        ('TV rack line not checked', runtime.replace('if(OpticalTrack.usable(rackView,now))', 'if(rackView!=null)')),
        ('TV ignores the track', runtime.replace('if(obs==null||acquiring){weaponState="电视遥控可发射"', 'if(true){weaponState="电视遥控可发射"')),
    ]
    for label, mutated in cases:
        with tempfile.TemporaryDirectory(prefix='eo-station-demo-') as temp:
            work=Pth(temp)
            tree=dict(sources)
            for name, source in tree.items():
                path=work/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(source,encoding='utf-8')
            dest=work/'com/yourname/radaraddon/eo/EoStationRuntime.java'
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_text(mutated, encoding='utf-8')
            files=[str(PKG/(name+'.java')) for name in names if name!='EoStationRuntime']+[str(p) for p in work.rglob('*.java')]
            subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'out'),*files],check=True)
            run=subprocess.run([runner,'-cp',str(work/'out'),'StationProbe'],capture_output=True,text=True)
            if run.returncode==0:
                raise SystemExit('demo unexpectedly passed: '+label)
            print('demo:', label)
            print((run.stderr or run.stdout)[-800:])


if __name__=='__main__':main()
