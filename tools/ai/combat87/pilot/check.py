"""Usage: python tools/ai/combat87/pilot/check.py TAOV_0.7.21.jar [mapped_forge.jar]

Execute the installed TAOV pilot bytecode in a minimal fake server. Compile the
real guard and extracted Forge hook bodies. The world and ticket calls are
spies. This test does not launch Minecraft or exercise Mixin transformation.
"""
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[4]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
PILOT = "com.verr1.taov.unstable.blocks.AiBoundFakePlayer"
A = "com.yourname.radaraddon."


def java_body(path, signature):
    src = (SRC / path).read_text(encoding="utf-8")
    begin = src.index(signature)
    return src[begin:src.index("\n\t}", begin) + 3]


def dump(jar, cls):
    return subprocess.check_output(["javap", "-classpath", str(jar), "-c", "-p", "-l", cls], text=True, encoding="utf-8")


def bytecode(taov, forge):
    client = dump(taov, PILOT).split("public void m_8119_();")[1].split("public static java.util.Set")[0]
    points = ["liveCounter:I", "dump:()V", "getShip:", "getPositionInWorld:", "m_6027_:(DDD)V", "m_8385_:"]
    offsets = [client.index(x) for x in points]
    assert offsets == sorted(offsets) and "line 94: 65" in client
    move = dump(forge, "net.minecraft.world.entity.Entity").split("void setPosRaw(double, double, double);")[1].split("LineNumberTable:")[0]
    assert move.count("Level.getChunk:(II)") == 1
    assert re.search(r"Level\.getChunk:\(II\).*?\n\s+\d+: pop", move)
    player = dump(forge, "net.minecraft.world.entity.player.Player")
    assert re.search(r"boolean isAlwaysTicking\(\);\s+Code:\s+0: iconst_1\s+1: ireturn", player)
    print("PASS TAOV lease/teleport/ticket order, Forge setPosRaw getChunk POP, always-ticking player", flush=True)


def fixtures():
    scope = (SRC / "mixin/MixinServerLevelRiderScope.java").read_text(encoding="utf-8")
    assert "RiderChunkGate.enter(entity, 1 | RiderChunkGate.NON_PASSENGER_HOOK);" in scope
    assert "RiderChunkGate.enter(passenger, 1);" in scope
    assert "NON_PASSENGER_HOOK = 32;" in (SRC / "world/RiderChunkGate.java").read_text(encoding="utf-8")
    headless = (SRC / "ai/AiPilotClientWork.java").read_text(encoding="utf-8")
    hook = java_body("mixin/MixinEntityRiderNoSyncChunk.java", "private LevelChunk radaraddon$riderNoSyncLoad")
    prior = java_body("vs2/FarCoordEntityGuard.java", "private static boolean aiPilotOverUnloaded")
    return {
    "com.mojang.authlib.GameProfile": "public record GameProfile(java.util.UUID id,String name) {}",
    "org.joml.Vector3dc": "public interface Vector3dc { double x(); double y(); double z(); }",
    "org.valkyrienskies.core.api.ships.properties.ShipTransform": """
        public interface ShipTransform {org.joml.Vector3dc getPositionInWorld();}""",
    "org.valkyrienskies.core.api.ships.ServerShip": """
        public interface ServerShip {org.valkyrienskies.core.api.ships.properties.ShipTransform getTransform();}""",
    "com.verr1.taov.unstable.management.AIPool": """
        public class AIPool {
            public org.valkyrienskies.core.api.ships.ServerShip ship;
            public java.util.Optional<?> getShipOf(long id) {return java.util.Optional.ofNullable(ship);}
        }""",
    "com.verr1.taov.unstable.AIServer": """
        import com.verr1.taov.unstable.management.AIPool;
        public class AIServer { public static final AIPool MANAGER=new AIPool(); }""",
    "net.minecraftforge.fml.ModList": """
        public class ModList {
            public static ModList get(){return new ModList();}
            public java.util.Optional<ModList> getModContainerById(String id) {
                return "taov_core".equals(id)?java.util.Optional.of(this):java.util.Optional.empty();
            }
            public ModList getModInfo(){return this;}
            public String getVersion(){return System.getProperty("version");}
        }""",
    "net.minecraft.world.level.chunk.LevelChunk": "public class LevelChunk {}",
    "net.minecraft.world.level.Level": """
        import net.minecraft.world.level.chunk.LevelChunk;
        public class Level {
            public int waits;
            public LevelChunk getChunk(int x,int z){waits++;return new LevelChunk();}
        }""",
    "net.minecraft.server.level.ServerChunkCache": """
        import net.minecraft.world.level.chunk.LevelChunk;
        public class ServerChunkCache {
            public final LevelChunk ready=new LevelChunk();
            public int moves,reads,lastX,lastZ;
            public LevelChunk getChunkNow(int x,int z){
                reads++;lastX=x;lastZ=z;return Math.abs(x)<=1 && Math.abs(z)<=1?ready:null;
            }
            public void m_8385_(ServerPlayer pilot){moves++;}
        }""",
    "net.minecraft.server.level.ServerLevel": """
        public class ServerLevel extends net.minecraft.world.level.Level {
            public final ServerChunkCache cache=new ServerChunkCache();
            public final java.util.List<ServerPlayer> pilots=new java.util.ArrayList<>();
            public ServerChunkCache getChunkSource(){return cache;}
            public ServerChunkCache m_7726_(){return cache;}
            public java.util.List<ServerPlayer> m_6907_(){return pilots;}
            public boolean m_7967_(net.minecraft.world.entity.Entity p){return pilots.add((ServerPlayer)p);}
        }""",
    A+"debug.AirCombatProbe": "public class AirCombatProbe {public static int n;public static void pilotDeferred(){n++;}}",
    A+"world.RiderChunkGate": """
        import net.minecraft.server.level.ServerPlayer;
        public class RiderChunkGate {
            public static boolean server=true;
            public static final int NON_PASSENGER_HOOK=32;
            public static int hooks;
            public static ServerPlayer current;
            public static boolean onServerThread(){return server;}
            public static ServerPlayer currentPlayerRead(){return server?current:null;}
            public static int hooksSeen(){return hooks;}
            public static void sawHook(int x){hooks|=x;}
            public static boolean open(Object o,int x,int z){return false;}
            public static boolean fast(Object o){return false;}
            public static void countAnswered(){}
        }""",
    A+"world.ChunkFreeWeapons": """
        public class ChunkFreeWeapons {
            public static boolean active(Object e){return false;}
            public static boolean supportsLogicalFlight(Object e){return false;}
        }""",
    A+"munition.runtime.MunitionRuntime": "public class MunitionRuntime {public static boolean managed(Object e){return false;}}",
    A+"testflight.craft.EscapeSeat": """
        public class EscapeSeat extends net.minecraft.world.entity.Entity {
            public int x,z;
            public EscapeSeat chunkPosition(){return this;}
            public Object getFirstPassenger(){return null;}
        }""",
    A+"ai.AiPilotClientWork": """
        import net.minecraft.server.level.ServerPlayer;
        import net.minecraftforge.common.util.FakePlayer;
        public final class AiPilotClientWork {
        """ + headless[headless.index("private static final String TYPE"):headless.index("/** Vanilla adds")] + "}",
    "net.minecraft.world.entity.Entity": """
        import net.minecraft.world.level.Level;
        import net.minecraft.world.level.chunk.LevelChunk;
        import net.minecraft.server.level.*;
        import com.yourname.radaraddon.world.*;
        import com.yourname.radaraddon.debug.AirCombatProbe;
        import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
        public class Entity {
            public enum RemovalReason { DISCARDED }
            public double x,z;
            public double getX(){return x;}
            public double getZ(){return z;}
            public Object getVehicle(){return null;}
            public LevelChunk move(Level l,int x,int z){return radaraddon$riderNoSyncLoad(l,x,z);}
            """ + hook + """
        }""",
    "net.minecraft.world.entity.player.Player": "public class Player extends net.minecraft.world.entity.Entity {}",
    "net.minecraft.server.level.ServerPlayer": """
        public class ServerPlayer extends net.minecraft.world.entity.player.Player {
            public ServerLevel world;
            public ServerLevel level(){return world;}
            public ServerLevel m_284548_(){return world;}
            public void m_6027_(double newX,double y,double newZ){
                x=newX;z=newZ;move(world,(int)Math.floor(x)>>4,(int)Math.floor(z)>>4);
            }
            public void m_146912_(){}
            public void m_142687_(RemovalReason reason){world.pilots.remove(this);}
        }""",
    "net.minecraftforge.common.util.FakePlayer": """
        public class FakePlayer extends net.minecraft.server.level.ServerPlayer {
            public FakePlayer(net.minecraft.server.level.ServerLevel l, com.mojang.authlib.GameProfile p){world=l;}
        }""",
    "probe.Check": (Path(__file__).with_name("Check.java.in").read_text(encoding="utf-8")).replace("// PREVIOUS_POSITION",prior),
    }


def test(taov, forge):
    bytecode(taov, forge)
    with TemporaryDirectory(prefix="taov-pilot-") as root:
        out = Path(root)
        with ZipFile(taov) as jar:
            assert b"Implementation-Version: 0.7.21" in jar.read("META-INF/MANIFEST.MF")
            metadata = jar.read("META-INF/mods.toml").decode("utf-8")
            assert 'modId="taov_core"' in metadata and 'version="0.7.21"' in metadata
            jar.extract(PILOT.replace(".", "/")+".class", out)
        files = []
        for cls, body in fixtures().items():
            pkg, name = cls.rsplit(".",1)
            path = out / (name+".java")
            path.write_text("package "+pkg+";\n"+body,encoding="utf-8")
            files.append(str(path))
        subprocess.run(["javac","-encoding","UTF-8","--release","17","-cp",root,"-d",root,
                        str(SRC/"world/AiPilotMove.java"),*files],check=True)
        for ver in ["0.7.21","0.7.22"]:
            subprocess.run(["java","-Dversion="+ver,"-cp",root,"probe.Check"],check=True)


if __name__ == "__main__":
    test(Path(sys.argv[1]), Path(sys.argv[2]) if len(sys.argv)>2 else next((ROOT/"build/fg_cache").rglob("*_mapped_official_1.20.1.jar")))
