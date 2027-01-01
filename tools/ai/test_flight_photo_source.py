"""JDK 17: exercise the production photo source and EO session with a recording client."""
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory
import unittest


JAVA = Path(__file__).resolve().parents[2] / "src/main/java"
MOD = "com.yourname.radaraddon."
EO = MOD + "client.eo."
NET = MOD + "eo.net."
FLIGHT = MOD + "testflight.craft.client."
REAL = [EO + "FlightPhotoSource", EO + "EoClientSession", NET + "EoAction"]

# A loaded-only fake world. No chunk creation, renderer, game files or network access.
STUBS = {
    "net.minecraft.core.BlockPos": """
public record BlockPos(int x, int y, int z) {
    public static final BlockPos ZERO = new BlockPos(0,0,0);
    public BlockPos immutable() { return this; }
}""",
    "net.minecraft.world.phys.Vec3": "public class Vec3 { public static final Vec3 ZERO=new Vec3(); public double x,y,z; }",
    "net.minecraft.world.phys.AABB": "public class AABB { public Vec3 getCenter(){return new Vec3();} }",
    "net.minecraft.client.Minecraft": """
import java.util.*;
import net.minecraft.core.BlockPos;
public class Minecraft {
    private static final Minecraft MC = new Minecraft();
    public static Minecraft getInstance(){return MC;}
    public Level level = new Level();
    public Player player = new Player();
    public Object connection = new Object();
    public Object getConnection(){return connection;}
    public static class Player {
        public Object seat = new Object();
        public long ship = 1;
        public boolean alive = true;
        public Object getVehicle(){return seat;}
        public boolean isAlive(){return alive;}
    }
    public static class Level {
        public int reads;
        public LinkedHashMap<BlockPos,BE> entries = new LinkedHashMap<>();
        public Level getChunkSource(){return this;}
        public Level getChunkNow(int x,int z){reads++;return x==0 && z==0 ? this : null;}
        public Map<BlockPos,BE> getBlockEntities(){return entries;}
    }
    public static class BE {
        public boolean removed;
        public BlockPos pos;
        public boolean isRemoved(){return removed;}
        public BlockPos getBlockPos(){return pos;}
    }
}""",
    MOD + "block.entity.LaserTargetingPodBlockEntity": """
public class LaserTargetingPodBlockEntity extends net.minecraft.client.Minecraft.BE {
    public LaserTargetingPodBlockEntity(net.minecraft.core.BlockPos p){pos=p;}
}""",
    MOD + "vs2.VsPhysics": """
import net.minecraft.client.Minecraft.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
public class VsPhysics {
    public record Carrier(long getId) {}
    public static Carrier clientCarrier(Player p){return new Carrier(p.ship);}
    public static boolean isLiveLevel(Level level){return level!=null;}
    public static Object seatedShip(Player p){return p.ship;}
    public static long shipId(Object ship){return (Long)ship;}
    public static Object shipAt(Level level,BlockPos p){return p.x()<0 ? 2L : 1L;}
    public static AABB localBounds(Object ship){return new AABB();}
}""",
    MOD + "LaserPodRackScan": "public class LaserPodRackScan {public static boolean isOpticalSeekerKind(int k){return k==1;}}",
    MOD + "client.HeadTrackRenderer": """
public class HeadTrackRenderer { public static net.minecraft.core.BlockPos activeRadarPos, activeFcrPos; }""",
    MOD + "client.display.SensorFeedCache": """
public class SensorFeedCache {
    public boolean hasLinkedLaserPod=true;
    public static SensorFeedCache getAirborne(net.minecraft.core.BlockPos p){return new SensorFeedCache();}
}""",
    MOD + "network.RequestEnterLaserPodPacket": "public record RequestEnterLaserPodPacket(net.minecraft.core.BlockPos radar) {}",
    MOD + "network.RadarAddonNetwork": """
public class RadarAddonNetwork {
    public static final RadarAddonNetwork INSTANCE=new RadarAddonNetwork();
    public RequestEnterLaserPodPacket sent;
    public void sendToServer(RequestEnterLaserPodPacket msg){sent=msg;}
}""",
    FLIGHT + "CraftClient": "public class CraftClient {public static boolean rotary;public static boolean rotaryView(){return rotary;}public static boolean ownsView(){return true;}public static boolean canPhoto(){return true;}}",
    MOD + "bread.entity.Seat2Entity": "public class Seat2Entity {}",
    MOD + "cannon.client.CannonRadarClient": """import net.minecraft.core.BlockPos;
public class CannonRadarClient {public static BlockPos mount; public static BlockPos turret(long id){return mount;}}""",
    FLIGHT + "FlightPhotoView": "public class FlightPhotoView {public static boolean visible=true;public static boolean selected(){return visible;}}",
    EO + "FlightPhotoWeapons": """
class FlightPhotoWeapons {
    static RackSeekerTile.Pylon selected(){
        var p=RackSeekerTile.selected;
        return p!=null && p.loaded() && p.pos()!=null && p.pos().x()>=0?p:null;
    }
}""",
    EO + "RackSeekerTile": """
public class RackSeekerTile {
    public record Pylon(boolean loaded, net.minecraft.core.BlockPos pos, int kind){net.minecraft.core.BlockPos rackPos(){return pos;}}
    static Pylon selected;
    static Pylon selectedPylon(){return selected;}
}""",
    NET + "EoStatePacket": """
public class EoStatePacket {
    public net.minecraft.core.BlockPos pos;
    public java.util.UUID session,selectedSource;
    public long tick,ackSeq=-1;
    public int laserCode,group,seekerMode;
}""",
    NET + "EoIntentPacket": """
public record EoIntentPacket(net.minecraft.core.BlockPos pos,java.util.UUID session,long seq,EoAction action,
        float yaw,float pitch,float zoom,int mode,int code,int group,java.util.UUID source,net.minecraft.world.phys.Vec3... point) {
    public static final int BEGIN_SUBVIEW=1, BEGIN_FLIGHT_SUBVIEW=2, AIM_SLEWING=1, ENTER_FLIGHT_SUBVIEW=2, TRACK_TURRET=0x100;
}""",
    NET + "EoFlightPacket": "public record EoFlightPacket(java.util.UUID missile,int mode) {}",
    NET + "EoTvIntentPacket": "public record EoTvIntentPacket(Object... fields) {}",
    NET + "EoNetwork": """
public class EoNetwork {
    public static final java.util.List<EoIntentPacket> sent=new java.util.ArrayList<>();
    public static void send(Object p){sent.add((EoIntentPacket)p);}
}""",
}

CHECK = """
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.client.HeadTrackRenderer;
import com.yourname.radaraddon.cannon.client.CannonRadarClient;
import com.yourname.radaraddon.eo.net.*;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import static com.yourname.radaraddon.eo.net.EoAction.*;
import static com.yourname.radaraddon.eo.net.EoNetwork.sent;

public class SourceCheck {
    static Minecraft mc=Minecraft.getInstance();
    static FlightPhotoSource s=new FlightPhotoSource();
    static BlockPos rack=new BlockPos(12,9,7), pod=new BlockPos(1,2,3), foreign=new BlockPos(-1,2,3);
    static int total;
    static void check(boolean ok,String name){total++;if(!ok)throw new AssertionError(name);}
    static boolean valid(){return s.valid(mc,System.nanoTime());}
    static boolean timeout(){return !s.valid(mc,System.nanoTime()+FlightPhotoSource.TIMEOUT);}
    static void expect(EoAction... actions){
        var list=sent.stream().map(EoIntentPacket::action).toList();
        check(list.equals(List.of(actions)),list+" expected "+Arrays.toString(actions));
        sent.clear();
    }
    static void confirm(){
        var ack=new EoStatePacket();
        ack.pos=EoClientSession.position();
        ack.session=EoClientSession.sessionId();
        EoClientSession.receive(ack);
        check(s.ready() && valid(),"confirmed session");
    }
    public static void main(String[] args){
        s.open(mc);
        check(!s.active() && mc.level.reads==25,"empty plane, bounded loaded-only search");
        RackSeekerTile.selected=new RackSeekerTile.Pylon(true,foreign,1);
        s.open(mc);
        check(!s.active(),"other ship's rack rejected");
        var removed=new LaserTargetingPodBlockEntity(pod);
        removed.removed=true;
        mc.level.entries.put(pod,removed);
        mc.level.entries.put(foreign,new LaserTargetingPodBlockEntity(foreign));
        s.open(mc);
        check(!s.active(),"removed and foreign pod rejected");
        expect();
        mc.level.entries.clear();

        RackSeekerTile.selected=new RackSeekerTile.Pylon(true,rack,1);
        s.open(mc);s.open(mc);
        check(s.rack() && s.at(rack) && !s.ready() && valid() && timeout(),"rack pending with timeout");
        check(sent.get(0).mode()==EoIntentPacket.BEGIN_FLIGHT_SUBVIEW,"flight subview flag");
        expect(BEGIN);
        confirm();
        check(timeout(),"confirmed session silence");
        check(!s.reselect(mc),"unchanged rack");
        RackSeekerTile.selected=new RackSeekerTile.Pylon(true,new BlockPos(18,5,8),1);
        check(s.reselect(mc) && !valid(),"switch rack invalidates old subview");
        RackSeekerTile.selected=new RackSeekerTile.Pylon(true,rack,1);
        var seat=mc.player.seat;
        mc.player.seat=null; check(!valid(),"dismount");
        mc.player.seat=new Object();check(!valid(),"seat replaced");
        mc.player.seat=seat;mc.player.ship=2;check(!valid(),"aircraft changed");
        mc.player.ship=1;
        var level=mc.level;
        mc.level=new Minecraft.Level();check(!valid(),"dimension changed");
        mc.level=level;
        mc.connection=null;check(!valid(),"disconnect");
        mc.connection=new Object();
        RackSeekerTile.selected=null;check(!valid(),"rack deselected");
        s.close(true);s.close(true);expect(UNTRACK,EXIT);

        mc.level.entries.put(pod,new LaserTargetingPodBlockEntity(pod));
        s.open(mc);
        check(s.active() && !s.rack() && valid() && timeout(),"pod grant pending");
        expect(ENTER);
        check(s.acceptPod(mc,pod) && s.at(pod) && !s.ready(),"approved native pod");
        check(sent.get(0).mode()==0,"native start");
        confirm();
        FlightPhotoView.visible=false;
        check(valid(),"hiding camera keeps session");
        s.close(true);
        expect(BEGIN,UNTRACK,LASER,EXIT);

        FlightPhotoView.visible=true;
        s.open(mc);check(s.acceptPod(mc,pod),"pod reopened");confirm();
        EoClientSession.begin(pod);
        UUID replacement=EoClientSession.sessionId();
        check(!valid() && !s.owns(),"same coordinate replacement nonce");
        expect(ENTER,BEGIN,EXIT,BEGIN);
        s.close(true);
        check(replacement.equals(EoClientSession.sessionId()),"replacement survives stale close");
        expect();
        EoClientSession.end();expect(EXIT);

        s.open(mc);s.close(false);
        FlightPhotoView.visible=false;
        check(s.acceptPod(mc,pod) && !s.active() && EoClientSession.sessionId()==null,"release delayed grant");
        check(!s.acceptPod(mc,pod),"consume delayed grant once");
        expect(ENTER,BEGIN,EXIT);
        FlightPhotoView.visible=true;
        s.open(mc);
        check(s.acceptPod(mc,foreign) && !s.active(),"wrong aircraft grant released");
        expect(ENTER,BEGIN,EXIT);
        s.open(mc);s.close(false);
        RackSeekerTile.selected=new RackSeekerTile.Pylon(true,rack,1);
        s.open(mc);var newSession=EoClientSession.sessionId();
        check(!s.acceptPod(mc,foreign),"recent cancel does not swallow foreign grant");
        check(s.acceptPod(mc,pod) && s.at(rack) && newSession.equals(EoClientSession.sessionId()),"late pod grant leaves rack intact");
        s.close(false);expect(ENTER,BEGIN,BEGIN,EXIT,EXIT);
        RackSeekerTile.selected=null;
        s.open(mc);s.close(false);var prior=mc.level;mc.level=new Minecraft.Level();
        check(!s.acceptPod(mc,pod),"world changed after cancellation");
        mc.level=prior;expect(ENTER);
        mc.level.entries.clear();
        HeadTrackRenderer.activeFcrPos=rack;
        s.open(mc);
        check(RadarAddonNetwork.INSTANCE.sent.radar().equals(rack) && valid(),"linked radar entry");
        s.close(false);s.forgetGrant();
        check(!s.acceptPod(mc,pod),"long press passes grant to full-screen owner");
        expect();
        com.yourname.radaraddon.testflight.craft.client.CraftClient.rotary=true;
        s.open(mc);
        check(s.waiting() && sent.get(0).mode()==EoIntentPacket.ENTER_FLIGHT_SUBVIEW,"rotary uses assembly even with linked radar");
        check(s.acceptPod(mc,foreign) && s.at(foreign),"rotary accepts authorized attached emitter");
        s.close(false);expect(ENTER,BEGIN,EXIT);
        HeadTrackRenderer.activeFcrPos=null;
        mc.player.seat=new com.yourname.radaraddon.bread.entity.Seat2Entity();
        CannonRadarClient.mount=rack;
        for(int kind : new int[]{0,2}) {
            RackSeekerTile.selected=kind==0?null:new RackSeekerTile.Pylon(true,rack,kind);
            s.open(mc);
            check(s.integral() && s.at(rack),"unarmed sight still available without pod");
            s.close(false);s.requestLaser(mc);
            check(s.waiting() && valid() && !s.integral(),"L switches to flight ENTER");
            check(sent.get(2).mode()==EoIntentPacket.ENTER_FLIGHT_SUBVIEW,"server verifies attached hulls");
            check(s.acceptPod(mc,foreign) && s.at(foreign),"server-authorized child pod accepted");
            confirm();s.close(true);expect(BEGIN,EXIT,ENTER,BEGIN,UNTRACK,LASER,EXIT);
        }
        s.requestLaser(mc);mc.player.ship=2;
        check(s.acceptPod(mc,foreign) && !s.active(),"parent changed before grant");
        expect(ENTER,BEGIN,EXIT);
        mc.player.ship=1;s.requestLaser(mc);mc.player.seat=null;
        check(s.acceptPod(mc,foreign) && !s.active(),"left seat before grant");
        expect(ENTER,BEGIN,EXIT);
        System.out.println("PASS "+total+" flight photo source/session checks");
    }
}
"""


class PhotoSourceTest(unittest.TestCase):
    def test_lifecycle(self):
        def source(name):
            return Path(*name.split(".")).with_suffix(".java")

        with TemporaryDirectory() as folder:
            root = Path(folder)
            files = [JAVA / source(name) for name in REAL]
            for name, body in {**STUBS, EO + "SourceCheck": CHECK}.items():
                file = root / source(name)
                file.parent.mkdir(parents=True, exist_ok=True)
                file.write_text("package " + name.rsplit(".", 1)[0] + ";\n" + body, encoding="utf-8")
                files.append(file)
            run(["javac", "--release", "17", "-encoding", "UTF-8", "-d", root, *files], cwd=root, check=True)
            run(["java", "-ea", "-cp", root, EO + "SourceCheck"], cwd=root, check=True)


if __name__ == "__main__":
    unittest.main()
