"""Run from repository root with JDK 17. Real experiment state machine with a simulated VS/MC API."""
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess
src=Path("src/main/java/com/yourname/radaraddon/vs2/PhysAttributionExperiment.java").resolve()
temp=TemporaryDirectory(prefix="vs-aba-")
out=Path(temp.name)

def stub(name,body):
    package,cls=name.rsplit(".",1)
    (out/(cls+".java")).write_text("package "+package+";\n"+body,encoding="utf8")

stub("net.minecraft.server.MinecraftServer","""
public class MinecraftServer {
    public int tick,players=1;
    public net.minecraft.server.level.ServerLevel level=new net.minecraft.server.level.ServerLevel(this);
    public int getPlayerCount(){return players;}
    public int getTickCount(){return tick;}
    public net.minecraft.server.level.ServerLevel getLevel(int id){return level;}
}
""")
stub("net.minecraft.server.level.ServerLevel","""
public record ServerLevel(net.minecraft.server.MinecraftServer getServer){
    public int dimension(){return 0;}
}
""")
stub("com.yourname.radaraddon.RadarAddonMod","""
public class RadarAddonMod {
    public static final RadarAddonMod LOGGER=new RadarAddonMod();
    public void info(String s,String message){System.out.println(message);}
}
""")
stub("com.yourname.radaraddon.vs2.AbaTest","""
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
class ShipQosManager {
    enum FreezeReason {EXPERIMENT,MANUAL}
    static FreezeReason owner;
    static int releases;
    static boolean isAutoSleep(){return false;}
    static FreezeReason reason(long id){return owner;}
    static void unfreezeShip(ServerLevel l,long id){
        assert owner==FreezeReason.EXPERIMENT;
        releases++;owner=null;
    }
    static boolean isolate(ServerLevel l,long id){
        if(owner!=null)return false;
        owner=FreezeReason.EXPERIMENT;return true;
    }
}
class PhysScoreRunner {static boolean busy(){return false;}}
class VSPhysicsSoftTuner {static boolean isEnabled(){return false;}}
class PhysicsLoadGovernor {static boolean isExtremeMode(){return false;}}
class IdleShipGate {
    static boolean eligibleNow(ServerLevel l,long id){return id==1 && ShipQosManager.owner==null;}
    static Set<Long> contacts(List<Object> v){return Set.of();}
}
class VsPhysics {
    static Object loadedShipById(ServerLevel l,long id){return id;}
    static List<Object> loadedShips(ServerLevel l){return List.of(1L);}
}
class PhysicsTelemetry {
    static PhysicsTelemetry snapshot(ServerLevel l){return new PhysicsTelemetry();}
    record Row(long id,boolean frozen){}
    List<Row> topSuspects(){return List.of(new Row(1,false));}
}
class VS2ReflectionHelper {
    record Pipeline(boolean running,double tps){}
    static Pipeline samplePipeline(MinecraftServer s){return new Pipeline(true,ShipQosManager.owner==null?20:50);}
}
class PhysicsIslandTelemetry {
    static int n=10;
    static int frames(){return n;}
    static PhysicsIslandTelemetry peek(){return new PhysicsIslandTelemetry();}
    long islandStepNsTotal(){return ShipQosManager.owner==null?100000000L:30000000L;}
}
public class AbaTest {
    static MinecraftServer s=new MinecraftServer();
    static void steps(int count){
        for(int i=0;i<count;i++){s.tick+=5;PhysAttributionExperiment.tick(s);}
    }
    public static void main(String[] args){
        assert !PhysAttributionExperiment.start(s.level,1,false);
        assert !PhysAttributionExperiment.startAuto(s.level);
        System.setProperty("radaraddon.vsTestWorld","true");
        assert !PhysAttributionExperiment.start(s.level,2,false);
        assert PhysAttributionExperiment.start(s.level,1,false);
        steps(16);assert ShipQosManager.owner==ShipQosManager.FreezeReason.EXPERIMENT;
        steps(16);assert ShipQosManager.owner==null;
        steps(16);assert !PhysAttributionExperiment.busy();
        assert PhysAttributionExperiment.tpsBefore()==20 && PhysAttributionExperiment.tpsAfter()==50;
        assert PhysAttributionExperiment.startAuto(s.level);
        steps(16);s.players=2;steps(1);
        assert !PhysAttributionExperiment.busy() && ShipQosManager.owner==null;
        s.players=1;assert PhysAttributionExperiment.start(s.level,1,false);
        steps(16);PhysicsIslandTelemetry.n=0;steps(16);
        assert !PhysAttributionExperiment.busy() && ShipQosManager.owner==null;
        PhysicsIslandTelemetry.n=10;assert PhysAttributionExperiment.start(s.level,1,false);
        steps(16);PhysAttributionExperiment.clear(s.level);
        assert ShipQosManager.owner==null && ShipQosManager.releases==4;
        assert PhysAttributionExperiment.start(s.level,1,false);steps(16);
        ShipQosManager.owner=ShipQosManager.FreezeReason.MANUAL;
        steps(1);assert !PhysAttributionExperiment.busy();
        assert ShipQosManager.owner==ShipQosManager.FreezeReason.MANUAL;
        System.out.println("PASS disabled by default, ABA, interrupted, missing data, cancel, manual takeover");
    }
}
""")
subprocess.run(["javac","-encoding","UTF-8","-d",out,*out.glob("*.java"),src],check=True,cwd=out)
subprocess.run(["java","-ea","-cp",out,"com.yourname.radaraddon.vs2.AbaTest"],check=True,cwd=out)
temp.cleanup()
