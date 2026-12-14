"""JDK 17. Exercise the actual Java sleep gate with fake level, hull, and wake collaborators."""
from pathlib import Path
import subprocess, tempfile
src=Path("src/main/java/com/yourname/radaraddon/vs2").resolve()
temp=tempfile.TemporaryDirectory(prefix='vs-idle-gate-')
out=Path(temp.name)
def stub(name,text):
    (out/(name.split('.')[-1]+'.java')).write_text('package '+name.rsplit('.',1)[0]+';\n'+text,encoding='utf8')
stub('net.minecraft.server.MinecraftServer',"""public class MinecraftServer {
   public int tick;
   public net.minecraft.server.level.ServerLevel level=new net.minecraft.server.level.ServerLevel(this);
   public int getTickCount(){return tick;}
   public java.util.List<net.minecraft.server.level.ServerLevel> getAllLevels(){return java.util.List.of(level);}
}""")
stub('net.minecraft.server.level.ServerLevel','public record ServerLevel(net.minecraft.server.MinecraftServer getServer){}')
stub('net.minecraft.world.phys.Vec3','public class Vec3 {public double x,y,z;public Vec3(double n){x=n;}public Vec3 scale(double a){return new Vec3(x*a);}}')
stub('net.minecraft.world.phys.AABB',"""public class AABB {
  public double minX,maxX;
  public AABB(double a,double b){minX=a;maxX=b;}
  public AABB expandTowards(Vec3 v){return new AABB(minX+Math.min(0,v.x),maxX+Math.max(0,v.x));}
  public AABB inflate(double a){return new AABB(minX-a,maxX+a);}
  public boolean intersects(AABB b){return minX<b.maxX && b.minX<maxX;}
}""")
stub('com.yourname.radaraddon.RadarAddonMod','public class RadarAddonMod{public static final RadarAddonMod LOGGER=new RadarAddonMod(); public void warn(String s,Throwable e){throw new AssertionError(e);}}')
stub('com.yourname.radaraddon.vs2.facade.ForceBus','public class ForceBus{public static boolean observeLegacyApplier(Object o,long id){return true;}}')
stub('com.yourname.radaraddon.vs2.GateTest',"""
import net.minecraft.world.phys.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import java.util.*;
class VS2ShipOps {
    static VS2ShipOps world=new VS2ShipOps();
    private Map<Long,Set<Integer>> shipIdToConstraints=new HashMap<>();
    static Object getShipObjectWorld(ServerLevel l){return world;}
    static void constrain(long id){world.shipIdToConstraints.put(id, Set.of(1));}
}
class ShipQosManager {
    static boolean on=true;
    static boolean isAutoSleep(){return on;}
    static boolean isAiNamedShip(Object o){return o.equals(3L);}
    static boolean isOccupied(ServerLevel l,Object o){return o.equals(4L);}
    static boolean mayClearStatic(long id){return id!=5;}
    static double distance=300;
    static double nearestPlayerDist(ServerLevel l,Object o,Vec3 p){return distance;}
    static boolean isFrozen(long id){return VsPhysics.frozen.contains(id);}
    static boolean unfreezeShip(ServerLevel l,long id){
        if(id!=1)throw new AssertionError("external static");
        IdleShipGate.woke(id);return VsPhysics.frozen.remove(id);
    }
}
class VsPhysics {
    static Set<Long> frozen=new HashSet<>(Set.of(6L));
    static List<Object> fleet=new ArrayList<>(List.of(1L,2L,3L,4L,5L,6L,7L,8L,9L,10L));
    static boolean isLiveLevel(ServerLevel l){return true;}
    static List<Object> loadedShips(ServerLevel l){return fleet;}
    static Object loadedShipById(ServerLevel l,long id){return fleet.contains(id)?id:null;}
    static boolean isShipInDimension(ServerLevel l,Object o){return true;}
    static boolean isStaticNow(Object o){return frozen.contains(o);}
    static boolean stationaryForSleep(Object o){return !o.equals(10L);}
    static boolean testFlightActive(long id){return false;}
    static int cruiseStepsPerSecond(Object o){return -1;}
    static long shipId(Object o){return (Long)o;}
    static Vec3 worldPos(Object o){return new Vec3(20*(Long)o);}
    static AABB worldBounds(Object o){double x=worldPos(o).x;return new AABB(x,x+3);}
    static Vec3 linearVelocity(Object o){return new Vec3(o.equals(10L)?-60:0);}
}
class KinematicShipVelocity {static boolean has(long id){return false;}}
class DeckRegistry {static boolean linked(long id){return id==7;}}
class TetherRegistry {
    static boolean active(long id,long t){return id==8;}
    static List<Long> links(long id){return List.of();}
}
class PhysScoreRunner {static boolean busy(){return false;} static boolean optsAllowed(){return false;}}
public class GateTest {
    static MinecraftServer s=new MinecraftServer();
    static void tick(int t){s.tick=t;IdleShipGate.tick(s);}
    static void sleep(){VsPhysics.frozen.add(1L);IdleShipGate.slept(1,s.level);}
    static void awake(){assert VsPhysics.frozen.equals(Set.of(6L));}
    public static void main(String[] a) {
        VS2ShipOps.constrain(2);
        for(int i=0;i<=1200;i+=20)tick(i);
        assert IdleShipGate.ready(s.level,1,1200) && IdleShipGate.eligibleNow(s.level,1);
        for(long i=2;i<=10;i++)assert !IdleShipGate.candidate(i):i;
        IdleShipGate.activity(1);
        assert !IdleShipGate.ready(s.level,1,200);
        tick(1220);assert !IdleShipGate.candidate(1);
        tick(1240);assert IdleShipGate.candidate(1);
        sleep();tick(1244);assert VsPhysics.frozen.contains(1L);
        ShipQosManager.distance=72;tick(1248);awake();
        ShipQosManager.distance=300;sleep();VS2ShipOps.constrain(1);tick(1252);awake();
        sleep();VsPhysics.fleet.remove(1L);tick(1256);awake();
        sleep();ShipQosManager.on=false;IdleShipGate.disabled();tick(1257);awake();
        assert !IdleShipGate.tracking();
        System.out.println("PASS proximity, motion, contact prediction, AI, occupancy, hold, deck, tether, constraints, control reset, unload, disable");
    }
}""")
subprocess.run(['javac','-encoding','UTF-8','-d',out,*out.glob('*.java'),src/'IdleShipGate.java',src/'IdleProof.java'],check=True,cwd=out)
subprocess.run(['java','-ea','-cp',out,'com.yourname.radaraddon.vs2.GateTest'],check=True,cwd=out)
temp.cleanup()
