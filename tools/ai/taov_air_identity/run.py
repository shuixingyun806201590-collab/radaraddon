"""Replay TAOV 0.7.21's default ship blackboard through the production compatibility bridge."""
import argparse
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from test_aam_air_only import method

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--root", type=Path, default=HERE.parents[2])
parser.add_argument("--baseline", type=Path, help="old TaovAllyIff.java, expected to reproduce the default type defect")
args = parser.parse_args()
production = args.root / "src/main/java/com/yourname/radaraddon"
bridge = (production / "compat/taov/TaovAirFlightBridge.java").read_text()
# Use the real reflective method and its real signature resolution. Writes are omitted
# from this harness; the fake dependency counts calls if any are attempted.
bridge = bridge[:bridge.index("\tprivate TaovAirFlightBridge()")] + "\n".join(
    method(bridge, signature) for signature in (
        "public static net.minecraft.world.phys.Vec3 flightFacing(",
        "private static synchronized boolean ensure(",
        "private static Method optional(",
        "private static Method findTickMute(",
    )
) + "\n}"
STUBS = {
    "net.minecraft.core.BlockPos": "public class BlockPos {}",
    "net.minecraft.core.Direction": "public record Direction(int getStepX,int getStepY,int getStepZ) {}",
    "net.minecraft.world.phys.Vec3": "public record Vec3(double x,double y,double z) {}",
    "net.minecraft.world.level.block.state.properties.DirectionProperty": 'public class DirectionProperty { public String getName(){return "facing";} }',
    "net.minecraft.world.level.block.state.BlockState": '''import java.util.List; import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
public class BlockState {
 public List<Object> getProperties(){return List.of(new DirectionProperty());}
 public Direction getValue(DirectionProperty p){return new Direction(0,0,1);}
}''',
    "net.minecraft.world.level.block.entity.BlockEntity": '''public class BlockEntity {
 public net.minecraft.world.level.block.state.BlockState getBlockState(){return new net.minecraft.world.level.block.state.BlockState();}
}''',
    "net.minecraftforge.fml.ModList": '''public class ModList {
 public static ModList get(){return new ModList();} public boolean isLoaded(String id){return true;}
}''',
    "net.minecraft.server.MinecraftServer": '''public class MinecraftServer {
 public int tick; public net.minecraft.server.level.ServerLevel level;
 public int getTickCount(){return tick;}
 public Iterable<net.minecraft.server.level.ServerLevel> getAllLevels(){return java.util.List.of(level);}
}''',
    "net.minecraft.server.level.ServerLevel": '''public class ServerLevel {
 public final net.minecraft.server.MinecraftServer server = new net.minecraft.server.MinecraftServer();
 public org.valkyrienskies.core.api.ships.ServerShip ship = new org.valkyrienskies.core.api.ships.ServerShip();
 public ServerLevel(){server.level=this;}
 public net.minecraft.server.MinecraftServer getServer(){return server;}
}''',
    "net.minecraft.server.level.ServerPlayer": '''public class ServerPlayer {
 public boolean isAlive(){return true;} public boolean isSpectator(){return false;}
 public net.minecraft.core.BlockPos blockPosition(){return new net.minecraft.core.BlockPos();}
}''',
    "org.valkyrienskies.core.api.ships.ServerShip": '''public class ServerShip {
 public com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork net = new com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork();
}''',
    "com.verr1.taov.unstable.ai.core.Address": "public class Address {}",
    "com.verr1.taov.unstable.ai.core.Blackboard": '''public class Blackboard {
 public com.verr1.taov.foundation.data.battles.AIVehicleBlackboard info = new com.verr1.taov.foundation.data.battles.AIVehicleBlackboard();
 public Object get(Address address){return info;}
}''',
    "com.verr1.taov.util.TaovAISpawningUtils": '''public class TaovAISpawningUtils {
 public static final com.verr1.taov.unstable.ai.core.Address AI_INFO = new com.verr1.taov.unstable.ai.core.Address();
}''',
    "com.verr1.taov.foundation.data.battles.AIVehicleBlackboard": '''public class AIVehicleBlackboard {
 public boolean hired,isFriendly; public String team="",type="taov_core:ship";
 public java.util.List<String> allies=java.util.List.of();
}''',
    "com.verr1.taov.foundation.data.TaovTeamShipsStorage": '''public class TaovTeamShipsStorage {
 public static TaovTeamShipsStorage get(net.minecraft.server.level.ServerLevel l){return new TaovTeamShipsStorage();}
 public TaovTeamShipsData get(long id){return new TaovTeamShipsData();}
}''',
    "com.verr1.taov.foundation.data.TaovTeamShipsData": 'public class TaovTeamShipsData { public String teamId=""; }',
    "com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork": '''import java.util.*; import java.util.function.Consumer;
import org.valkyrienskies.core.api.ships.ServerShip; import com.verr1.taov.unstable.ai.core.Blackboard;
public class AIBlockNetwork {
 public final List<Object> objects=new ArrayList<>(); public final Blackboard data=new Blackboard();
 public int scans;
 public static AIBlockNetwork get(ServerShip ship){return ship.net;}
 public Blackboard getAttachedData(){return data;}
 public <T> void forEachObject(Class<T> type, Consumer<T> action){scans++;objects.stream().filter(type::isInstance).map(type::cast).forEach(action);}
}''',
    "com.verr1.taov.blocks.ai_air.AIAirBlockEntity": '''public class AIAirBlockEntity {
 public void setShouldAITick(boolean value){throw new AssertionError("classification wrote AI state");}
}''',
    "com.verr1.taov.blocks.ai_flight.AIFlightBlockEntity": '''public class AIFlightBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public void overrideTargetDirection(org.joml.Vector3dc direction){throw new AssertionError("classification wrote flight direction");}
}''',
    "org.joml.Vector3dc": "public interface Vector3dc {}",
    "org.joml.Vector3d": "public class Vector3d implements Vector3dc {public Vector3d(double x,double y,double z) {}}",
    "com.yourname.radaraddon.vs2.VS2ReflectionHelper": '''import net.minecraft.server.level.ServerLevel;
public class VS2ReflectionHelper {
 public static Object getLoadedShipById(ServerLevel l,long id){return l.ship;}
 public static Object getShipById(ServerLevel l,long id){return l.ship;}
 public static Object asLoadedServerShip(Object ship){return ship;}
 public static Object getShipManagingPos(ServerLevel l,net.minecraft.core.BlockPos pos){return l.ship;}
 public static long getShipId(Object ship){return ship==null?0:7;}
 public static boolean isLiveMinecraftLevel(ServerLevel l){return l!=null;}
}''',
    "com.yourname.radaraddon.vs2.FarCoordEntityGuard": "public class FarCoordEntityGuard {public static boolean isForgeFakePlayer(Object p){return false;}}",
    "com.yourname.radaraddon.IffRegistry": "public class IffRegistry {public static boolean isFriend(Object l,long own,long other){return false;}}",
    "com.yourname.radaraddon.ai.AiFeud": "public class AiFeud {public static boolean active(Object l,long own,long other){return false;}}",
    "com.yourname.radaraddon.compat.taov.TaovFactionBridge": 'public class TaovFactionBridge {public static String teamKey(Object p){return "";}}',
}
with tempfile.TemporaryDirectory() as temp:
    temp = Path(temp)
    for name, content in STUBS.items():
        target = temp / (name.replace(".", "/") + ".java")
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text("package " + name.rpartition(".")[0] + ";\n" + content)
    target = temp / "com/yourname/radaraddon/compat/taov/TaovAirFlightBridge.java"
    target.write_text(bridge)
    source = args.baseline or production / "compat/taov/TaovAllyIff.java"
    sources = [str(p) for p in temp.rglob("*.java")] + [str(source), str(HERE / "Probe.java")]
    output = temp / "classes"
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-d", str(output), *sources], check=True)
    subprocess.run(["java", "-cp", str(output), "Probe", "baseline" if args.baseline else "candidate"], check=True)
