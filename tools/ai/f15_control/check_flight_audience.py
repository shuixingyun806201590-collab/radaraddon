"""Exercise production flight broadcasts without starting Forge or reading a world."""
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory

craft = Path(__file__).resolve().parents[3] / "src/main/java/com/yourname/radaraddon/testflight/craft"
network = (craft / "CraftNetwork.java").read_text(encoding="utf8")
effect = (craft / "FlightEffect.java").read_text(encoding="utf8")
send = network[network.index("    static ", network.index("    public static void init()")):]
broadcast = effect[effect.index("public record FlightEffect"):effect.index("    static void encode")]
broadcast = broadcast.replace("public record", "record").replace("net.minecraft.server.level.ServerPlayer", "ServerPlayer")

stubs = """
import java.util.*;
import java.util.function.Supplier;

class Connection {
    Object channel = new Object();
    boolean connected = true, modded = true;
    Object channel(){ return channel; }
    boolean isConnected(){ return connected; }
}
class Listener { Connection connection = new Connection(); }
class ServerPlayer {
    Listener connection = new Listener();
    Vec3 eye = new Vec3(0);
}
class FakePlayer extends ServerPlayer {}
record ResourceLocation() { ResourceLocation location(){ return this; } }
record ServerLevel(List<ServerPlayer> players) {
    ResourceLocation dimension(){ return new ResourceLocation(); }
}
record Vec3(double x) {
    double lengthSqr(){ return x*x; }
    double distanceToSqr(Vec3 other){ return (x-other.x)*(x-other.x); }
}
class VsPhysics { static Vec3 viewerPosition(ServerPlayer p){ return p.eye; } }
record CraftStatePacket() {}
class PacketDistributor {
    static final PacketDistributor PLAYER = new PacketDistributor();
    ServerPlayer with(Supplier<ServerPlayer> player){ return player.get(); }
}
class Channel {
    List<ServerPlayer> sent = new ArrayList<>();
    boolean isRemotePresent(Connection c){
        Objects.requireNonNull(c.channel(), "Forge requires a channel");
        if(!c.isConnected())throw new AssertionError("probed closed channel");
        return c.modded;
    }
    void send(ServerPlayer player, Object msg){ sent.add(player); }
}
class CraftNetwork {
    static final Channel CHANNEL = new Channel();
"""

checks = """
class Check {
    static void expect(ServerPlayer... expected){
        if(!CraftNetwork.CHANNEL.sent.equals(List.of(expected)))throw new AssertionError("wrong audience");
        CraftNetwork.CHANNEL.sent.clear();
    }
    public static void main(String[] args){
        var pilot = new ServerPlayer();
        var first = new ServerPlayer();
        var last = new ServerPlayer();
        var far = new ServerPlayer();
        last.eye = new Vec3(5000);
        far.eye = new Vec3(5001);
        var absent = new ServerPlayer();
        absent.connection.connection.channel = null;
        var closed = new ServerPlayer();
        closed.connection.connection.connected = false;
        var noListener = new ServerPlayer();
        noListener.connection = null;
        var noConnection = new ServerPlayer();
        noConnection.connection.connection = null;
        var vanilla = new ServerPlayer();
        vanilla.connection.connection.modded = false;
        var skip = List.of(absent, closed, noListener, noConnection, vanilla, new FakePlayer());
        var viewers = new ArrayList<>(List.of(pilot, first));
        viewers.addAll(skip);
        viewers.addAll(List.of(last, far));
        var level = new ServerLevel(viewers);
        var at = new Vec3(0);
        FlightEffect.sendExcept(level, FlightEffect.BOOST, at, at, pilot);
        expect(first, last);
        FlightEffect.send(level, FlightEffect.SEPARATE, at, at);
        expect(pilot, first, last);
        for(var player:skip)CraftNetwork.send(player, new CraftStatePacket());
        CraftNetwork.send(pilot, new CraftStatePacket());
        expect(pilot);
        absent.connection.connection.channel = new Object();
        FlightEffect.send(level, FlightEffect.FALL, at, at);
        expect(pilot, first, absent, last);
        System.out.println("Flight audience checks passed");
    }
}
"""
with TemporaryDirectory(prefix="flight-audience-") as folder:
    source = Path(folder) / "Check.java"
    source.write_text(stubs + send + broadcast + "}" + checks, encoding="utf8")
    run(["javac", "-encoding", "UTF-8", str(source)], check=True)
    run(["java", "-cp", folder, "Check"], check=True)
