"""Exercise the production server tick and retry queue with in-memory game boundaries."""
from pathlib import Path
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
SRC = HERE.parents[2] / "src/main/java/com/yourname/radaraddon"
VSR = SRC / "server/vsr"
resend = (VSR / "ShipChunkResendServer.java").read_text(encoding="utf-8")
empty = resend[resend.index("    static boolean isEmpty("):resend.index("    /**\n     * Sends each loaded")]
fixtures = {
    "javax.annotation.Nullable": "public @interface Nullable {}",
    "net.minecraftforge.fml.common.Mod": "public @interface Mod { @interface EventBusSubscriber {String modid();} }",
    "net.minecraftforge.eventbus.api.EventPriority": "public enum EventPriority { LOW }",
    "net.minecraftforge.eventbus.api.SubscribeEvent": "public @interface SubscribeEvent { EventPriority priority() default EventPriority.LOW; }",
    "net.minecraftforge.event.server.ServerStoppedEvent": "public class ServerStoppedEvent {}",
    "net.minecraftforge.event.TickEvent": """public class TickEvent {
        public enum Phase { END }
        public static class ServerTickEvent { public Phase phase = Phase.END; }
    }""",
    "net.minecraftforge.server.ServerLifecycleHooks": """public class ServerLifecycleHooks {
        public static MinecraftServer current;
        public static MinecraftServer getCurrentServer(){return current;}
    }""",
    "net.minecraft.resources.ResourceKey": "public record ResourceKey<T>(int id) {}",
    "net.minecraft.world.level.Level": "public class Level {}",
    "net.minecraft.world.level.ChunkPos": """public record ChunkPos(long key) {
        public static int getX(long c){return (int)c;}
        public static int getZ(long c){return (int)(c >> 32);}
        public long toLong(){return key;}
    }""",
    "net.minecraft.world.level.chunk.LevelChunkSection": "public record LevelChunkSection(boolean hasOnlyAir) {}",
    "net.minecraft.world.level.chunk.LevelChunk": "public record LevelChunk(ChunkPos getPos, LevelChunkSection[] getSections) {}",
    "net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket": """
        public record ClientboundLevelChunkWithLightPacket(LevelChunk chunk,Object light,Object a,Object b){
            public static int created;
            public ClientboundLevelChunkWithLightPacket { created++; }
        }""",
    "net.minecraft.server.level.TicketType": """public class TicketType<T> {
        public static <T> TicketType<T> create(String name,Comparator<T> cmp,int ttl){return new TicketType<>();}
    }""",
    "net.minecraft.server.MinecraftServer": """public class MinecraftServer {
        public ServerLevel level = new ServerLevel(this);
        public Map<UUID,ServerPlayer> users = new HashMap<>();
        public List<ServerLevel> getAllLevels(){return List.of(level);}
        public ServerLevel getLevel(ResourceKey<Level> key){return level.dimension().equals(key) ? level : null;}
        public MinecraftServer getPlayerList(){return this;}
        public ServerPlayer getPlayer(UUID id){return users.get(id);}
    }""",
    "net.minecraft.server.level.ServerPlayer": """public class ServerPlayer {
        public UUID id = UUID.randomUUID();
        public ServerPlayer connection = this;
        public ServerLevel level;
        public boolean gone, removed;
        public List<LevelChunk> packets = new ArrayList<>();
        public ServerPlayer(ServerLevel l){level=l; l.server.users.put(id,this);}
        public UUID getUUID(){return id;}
        public ServerLevel serverLevel(){return level;}
        public boolean hasDisconnected(){return gone;}
        public boolean isRemoved(){return removed;}
        public void send(ClientboundLevelChunkWithLightPacket packet){packets.add(packet.chunk());}
    }""",
    "net.minecraftforge.common.util.FakePlayer": "public class FakePlayer extends ServerPlayer {public FakePlayer(ServerLevel l){super(l);}}",
    "net.minecraft.server.level.ServerLevel": """public class ServerLevel extends Level {
        public final MinecraftServer server;
        public Map<Integer,LevelChunk> chunks = new HashMap<>();
        public Map<Integer,List<ServerPlayer>> watching = new HashMap<>();
        public int tickets;
        public ServerLevel(MinecraftServer server){this.server = server;}
        public ResourceKey<Level> dimension(){return new ResourceKey<>(1);}
        public ServerLevel getChunkSource(){return this;}
        public Object getLightEngine(){return this;}
        public int getSectionsCount(){return 2;}
        public LevelChunk getChunkNow(int x,int z){return chunks.get(x);}
        public MinecraftServer getServer(){return server;}
        public void addRegionTicket(TicketType<Long> t,ChunkPos p,int r,long id){tickets++;}
        public void removeRegionTicket(TicketType<Long> t,ChunkPos p,int r,long id){}
    }""",
    "com.yourname.radaraddon.vs2.VsPhysics": """public class VsPhysics {
        public static long[] active;
        public static boolean dimension,loaded,claim;
        public static boolean isLiveLevel(ServerLevel l){return l!=null;}
        public static List<Object> allShips(ServerLevel l){return List.of(l);}
        public static long shipId(Object s){return 7;}
        public static Object shipById(ServerLevel l,long id){return id==7 ? l : null;}
        public static Object loadedShipById(ServerLevel l,long id){return loaded ? shipById(l,id) : null;}
        public static boolean isShipInDimension(ServerLevel l,Object ship){return dimension && ship==l;}
        public static boolean inChunkClaim(Object ship,int x,int z){return claim;}
        public static long[] activeChunks(Object ship){return active;}
        public static List<ServerPlayer> playersWatchingShipChunk(ServerLevel l,int x,int z){
            return l.watching.getOrDefault(x,List.of());
        }
    }""",
    "com.yourname.radaraddon.world.FlightFramePressure": "public class FlightFramePressure { public static int recent(long n){return 0;} }",
    "com.yourname.radaraddon.world.FlightWorkPressure": "public class FlightWorkPressure { public static int level(){return 2;} }",
    "com.yourname.radaraddon.server.vsr.ShipChunkResendServer": """
        public class ShipChunkResendServer {
            static boolean autoEnabled = true;
            static void log(long id,int[] counts,int pass){}
    """ + empty + "}",
    "com.yourname.radaraddon.RadarAddonLog": """public class RadarAddonLog {
        public static void info(String s){}
        public static void warn(String s,Throwable ex){throw new AssertionError(s,ex);}
    }""",
}

imports = """
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.chunk.*;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
"""

with tempfile.TemporaryDirectory(dir=HERE, prefix="server-") as temp:
    sources = [VSR / "ShipChunkGrowthResend.java", VSR / "ShipRetryQueue.java", HERE / "ClearResendChecks.java"]
    for name, body in fixtures.items():
        package, cls = name.rsplit(".", 1)
        target = Path(temp) / (cls + ".java")
        target.write_text(f"package {package};\n" + imports + body, encoding="utf-8")
        sources.append(target)
    subprocess.run(["javac", "-J-Xmx96m", "-J-XX:ActiveProcessorCount=2", "-proc:none", "--release", "17",
                    "-encoding", "UTF-8", "-d", temp, *sources], check=True)
    subprocess.run(["java", "-Xmx48m", "-XX:ActiveProcessorCount=2", "-cp", temp,
                    "com.yourname.radaraddon.server.vsr.ClearResendChecks"], check=True)
