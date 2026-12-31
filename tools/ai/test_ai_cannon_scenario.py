"""Replay real compiled pilot, bridge, flight manager and rounds with world and packet sinks.
python tools/ai/test_ai_cannon_scenario.py build/director.cp build/classes/java/main
"""
from pathlib import Path
import os
import subprocess
import sys
import tempfile

ROOT = "com.yourname.radaraddon."
COMMON = """
import net.minecraft.world.phys.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import com.yourname.radaraddon.cannon.*;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
"""
STUBS = {
    "net.minecraft.world.level.Level": "public class Level {}",
    "net.minecraft.resources.ResourceKey": """
public class ResourceKey {
    public ResourceLocation location() {return new ResourceLocation("radaraddon","test");}
}""",
    "net.minecraft.server.level.ServerLevel": """
public class ServerLevel extends net.minecraft.world.level.Level {
    public long time;
    public final net.minecraft.util.RandomSource random=net.minecraft.util.RandomSource.create(73L);
    public long getGameTime(){return time;}
    public int getSeaLevel(){return 63;}
    public int getMaxBuildHeight(){return 320;}
    public net.minecraft.resources.ResourceKey dimension(){return new net.minecraft.resources.ResourceKey();}
}""",
    ROOT+"vs2.VS2ReflectionHelper": """
public class VS2ReflectionHelper {
    public static boolean isLiveMinecraftLevel(net.minecraft.world.level.Level world){return true;}
    public static Vec3 getRawPositionInWorld(Object hull){return Vec3.ZERO;}
    public static Vec3 getShipNose(Object hull){return new Vec3(0,0,1);}
    public static AABB getShipAABB(Object hull){return new AABB(-2,-2,-5,2,2,5);}
}""",
    ROOT+"vs2.VsShipCache": """
public class VsShipCache {
    public static java.util.Collection<?> all(ServerLevel level){return java.util.List.of();}
}""",
    ROOT+"vs2.VsPhysics": """
public class VsPhysics {
    public static Vec3 directionToWorld(Object hull,Vec3 up,boolean render){return up;}
    public static Vec3 pointToLocal(Object hull,Vec3 at,boolean render){return at;}
}""",
    ROOT+"debug.AirCombatProbe": """
public class AirCombatProbe {
    public static void aircraftRounds(boolean tail,int added){}
}""",
    ROOT+"cannon.CannonTracePacket": """
public record CannonTracePacket(ResourceLocation dim,AircraftCannonProfile gun,java.util.List<Trace> traces,long tick) {
    public record Trace(int id,Vec3 muzzle,Vec3 velocity,CannonAmmo ammo,boolean tracer){}
    public static int count;
    public void broadcast(ServerLevel l){count+=traces.size();}
}""",
    ROOT+"cannon.CannonFxPacket": """
public record CannonFxPacket(AircraftCannonProfile gun,boolean airburst,ShipAnchorPoint muzzle,Vec3 forward,
        Vec3 right,Vec3 velocity,long sourceShip,int fired,int firstBore){
    public static int count;
    public void broadcast(ServerLevel l){assert !airburst && muzzle.onShip(); count+=fired;}
}""",
    ROOT+"cannon.seat.CannonAudioPacket": """
public record CannonAudioPacket(ResourceLocation dim,long source,AircraftCannonProfile gun,int action,ShipAnchorPoint point){
    public static int pulses;
    public void broadcast(ServerLevel l){assert action==1; pulses++;}
}""",
    ROOT+"cannon.PilotReplay": """
import com.yourname.radaraddon.ai.AiNoseGun;
import com.yourname.radaraddon.cannon.seat.CannonAudioPacket;
public class PilotReplay {
    public static void main(String[] args){
        for(var profile:new AircraftCannonProfile[]{AircraftCannonProfile.TWIN,AircraftCannonProfile.ROTARY_20}){
            var pilot=profile==AircraftCannonProfile.TWIN?new AiNoseGun():new AiNoseGun(profile);
            pilot.virtual(true);
            pilot.continuous(profile==AircraftCannonProfile.ROTARY_20);
            var level=new ServerLevel();
            Object hull=new Object();
            int total=0, pulses=0, last=-100;
            CannonAudioPacket.pulses=CannonFxPacket.count=CannonTracePacket.count=0;
            for(int t=0;t<800;t++,level.time++){
                assert pilot.ammoAvailable(level,hull);
                int limit=t<2?1:Integer.MAX_VALUE;
                int fired=pilot.fireCounted(level,hull,9,0,0,150,.97,limit);
                int expected=profile==AircraftCannonProfile.TWIN && t%160>=60?0:Math.min(2,limit);
                assert fired==expected : t+" got "+fired+" wanted "+expected;
                if(fired>0 && t-last>=CannonSoundRules.PULSE_TICKS){pulses++; last=t;}
                total+=fired;
            }
            assert total>500 && CannonTracePacket.count==total && CannonFxPacket.count==total;
            assert pulses==CannonAudioPacket.pulses;
            assert pilot.fireCounted(level,hull,9,0,0,150,.97,0)==0;
            assert pilot.fireCounted(level,hull,9,0,0,-150,.97,2)==0;
            var shots=AutocannonBallisticsManager.active(level);
            assert shots.size()==total;
            int i=0;
            for(var shot:shots){
                var ammo=i++%2==0?CannonAmmo.HEI:CannonAmmo.API;
                assert shot.ammoType()==ammo && shot.profile()==profile && shot.tracer();
                assert Math.abs(shot.getDeltaMovement().length()-profile.speed(ammo))<1e-8;
                assert shot.position().z>5;
            }
            System.out.println(profile+" passed, ticks=800 rounds="+total+" traced="+CannonTracePacket.count+
                    " muzzle="+CannonFxPacket.count+" pulses="+pulses);
        }
    }
}"""
}


def run():
    libs = Path(sys.argv[1]).read_text(encoding="utf-8-sig").strip()
    cp = os.pathsep.join([str(Path(arg).resolve()) for arg in sys.argv[2:]] + [libs])
    with tempfile.TemporaryDirectory() as td:
        files = []
        for key, body in STUBS.items():
            package, name = key.rsplit(".", 1)
            path = Path(td, name + ".java")
            path.write_text("package " + package + ";" + COMMON + body, encoding="utf-8")
            files.append(str(path))
        subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", td, *files], check=True)
        subprocess.run(["java", "-ea", "-Xmx384m", "-cp", td + os.pathsep + cp, ROOT+"cannon.PilotReplay"], check=True)


if __name__ == "__main__":
    run()
