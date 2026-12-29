"""Run the actual warmup HUD draw entry point against a deterministic client fixture."""
from pathlib import Path
import argparse
import subprocess
import tempfile

parser = argparse.ArgumentParser()
parser.add_argument("source", type=Path, nargs="?", help="AamWarmupClient.java to test (defaults to the checkout copy)")
controls = parser.add_mutually_exclusive_group()
controls.add_argument("--close-baseline", action="store_true", help="require reproduction of the old close radar blind zone and rack direction mismatch")
controls.add_argument("--radar-pose-baseline", action="store_true", help="require reproduction of the high-speed radar lock defect")
controls.add_argument("--status-baseline", action="store_true", help="require reproduction of the pre-fix HUD status/axis defects")
controls.add_argument("--baseline", action="store_true", help="require reproduction of the pre-fix defects")
parser.add_argument("--checkout", type=Path, default=Path.cwd(), help="repository root (default: current working directory)")
args = parser.parse_args()
production = args.checkout/"src/main/java/com/yourname/radaraddon"
source_under_test = args.source or production/"client/hmd/AamWarmupClient.java"
stubs = {}
def stub(package, name, source):
    stubs[package.replace(".", "/") + "/" + name + ".java"] = "package " + package + ";\n" + source

base = "com.yourname.radaraddon."
stub("net.minecraft.world.phys", "Vec3", """public class Vec3 {
    public final double x, y, z;
    public static final Vec3 ZERO = new Vec3(0,0,0);
    public Vec3(double x, double y, double z) { this.x=x; this.y=y; this.z=z; }
    public Vec3 add(Vec3 v) { return new Vec3(x+v.x,y+v.y,z+v.z); }
    public Vec3 add(double a,double b,double c) { return new Vec3(x+a,y+b,z+c); }
    public Vec3 subtract(Vec3 v) { return new Vec3(x-v.x,y-v.y,z-v.z); }
    public Vec3 scale(double n) { return new Vec3(x*n,y*n,z*n); }
    public double lengthSqr() { return x*x+y*y+z*z; }
    public double length() { return Math.sqrt(lengthSqr()); }
    public Vec3 normalize() { return scale(1/length()); }
    public double dot(Vec3 other) { return x*other.x+y*other.y+z*other.z; }
    public static Vec3 atLowerCornerOf(net.minecraft.core.Direction d){return new Vec3(d.getStepX(),d.getStepY(),d.getStepZ());}
    public static Vec3 atCenterOf(net.minecraft.core.BlockPos p) {
        return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);
    }
}""")
stub("net.minecraft.util", "Mth", """public class Mth {
    public static double clamp(double value, double min, double max){return Math.min(max,Math.max(min,value));}
    public static int clamp(int value, int min, int max){return Math.min(max,Math.max(min,value));}
}""")
stub("net.minecraft.core", "BlockPos", """public record BlockPos(int getX,int getY,int getZ) {
    public BlockPos immutable(){ return this; }
    public long asLong(){return getX*100000L+getY*100+getZ;}
}""")
stub("net.minecraft.core","Direction","""public record Direction(int getStepX, int getStepY, int getStepZ) {public Direction getNormal(){return this;}}""")
stub("net.minecraft.world.level.block.state","BlockState","""public class BlockState {
    public Object getBlock(){return this;} public boolean isAir(){return false;}
}""")
stub("com.yourname.radaraddon.fleet","FleetLauncherKind","public enum FleetLauncherKind {KH38MT_RACK}")
stub("com.yourname.radaraddon.fleet","FleetLauncherBlock","public class FleetLauncherBlock {public FleetLauncherKind kind;}")
stub("com.yourname.radaraddon.fleet","Kh38Mount","""public class Kh38Mount {
    public static net.minecraft.world.phys.Vec3 seekerOrigin(net.minecraft.core.BlockPos p,net.minecraft.core.Direction f){return null;}
}""")
rack_source = (production / "bread/procedures/RackVsLaunch.java").read_text(encoding="utf-8")
point_method = ""
point_start = rack_source.find("    public static Vec3 localOpticalOrigin(")
if point_start >= 0:
    point_end = rack_source.index("    public static Direction facing(", point_start)
    point_method = rack_source[point_start:point_end]
stub("com.yourname.radaraddon.bread.procedures","RackVsLaunch","""import net.minecraft.core.*;
import net.minecraft.world.phys.Vec3;import net.minecraft.world.level.block.state.BlockState;
public class RackVsLaunch{
    static class Lmur305RackBlock {
        static Vec3 railCenter(BlockState s,BlockPos p,int shift){throw new AssertionError("unexpected optical rail");}
    }
    static class RackVisualShift {static int cachedPacked(BlockPos p){throw new AssertionError("unexpected rack shift");}}
    public static Direction direction = new Direction(0,0,1);
    public static Direction facing(BlockState state){return direction;}
""" + point_method + "\n}")
stub("net.minecraft.world.level", "Level", """public class Level {
    public boolean rackChunk;
    public boolean hasChunkAt(net.minecraft.core.BlockPos p){return rackChunk;}
    public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){
        if (!rackChunk) throw new AssertionError("unloaded rack"); return new net.minecraft.world.level.block.state.BlockState();
    }
    public long tick; public long getGameTime() { return tick; }
}""")
stub("net.minecraft.client", "Minecraft", """public class Minecraft {
    public static final Minecraft MC = new Minecraft();
    public static Minecraft getInstance() { return MC; }
    public final net.minecraft.world.level.Level level = new net.minecraft.world.level.Level();
    public final Window window = new Window();
    public final Player player = new Player();
    public Window getWindow() { return window; }
    public static class Window {
        public int getGuiScaledWidth(){return 1280;} public int getGuiScaledHeight(){return 720;}
        public long getWindow(){return 1;}
    }
    public static class Player {public void playSound(Object s, float vol, float pitch){}}
}""")
for name in ("Font","GuiGraphics"):
    stub("net.minecraft.client.gui",name,"public class " + name + " {}")
stub("net.minecraft.sounds","SoundEvents","""public class SoundEvents {
    public static Object EXPERIENCE_ORB_PICKUP = new Object();
    public static Holder NOTE_BLOCK_BIT = new Holder(), NOTE_BLOCK_DIDGERIDOO = new Holder();
    public static class Holder {public Object value(){return this;}}
}""")
stub("net.minecraftforge.api.distmarker","Dist","public enum Dist { CLIENT }")
stub("net.minecraftforge.eventbus.api","SubscribeEvent","public @interface SubscribeEvent {}")
stub("net.minecraftforge.fml.common","Mod","""public @interface Mod {
    public @interface EventBusSubscriber {
        String modid(); Bus bus(); net.minecraftforge.api.distmarker.Dist value(); enum Bus {FORGE}
    }
}""")
stub("org.jetbrains.annotations","Nullable","public @interface Nullable {}")
stub("org.lwjgl.glfw","GLFW","""public class GLFW {
    public static int key=0; public static final int GLFW_PRESS=1,GLFW_KEY_SPACE=32;
    public static int glfwGetKey(long win,int index){return key;}
}""")
stub("net.minecraftforge.client.event","MovementInputUpdateEvent","""public class MovementInputUpdateEvent {
    public Object getEntity(){return null;} public Input getInput(){return new Input();}
    public static class Input {public boolean jumping;}
}""")
stub(base[:-1],"RadarAddonMod","public class RadarAddonMod {public static final String MOD_ID=\"radaraddon\";}")
stub(base+"client","HeadTrackRenderer","public class HeadTrackRenderer {public static Object activeRadarPos,activeFcrPos;}")
stub(base+"client","ControlCraftCameraCompat","""import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Minecraft;
public class ControlCraftCameraCompat {
    public static Vec3 eye = Vec3.ZERO;
    public static Vec3 eyePos(Minecraft mc){return eye;}
    public static Vec3 lookVec(Minecraft mc){return new Vec3(0,0,1);}
}""")
stub(base+"client.display","SensorFeedCache","""import java.util.*;
import net.minecraft.world.phys.Vec3;
public class SensorFeedCache {
    public static class AirborneFeed {
        public Vec3 radarPos,targetPos,targetVel; public long updatedAtMs,observationUpdatedAtMs,primaryLockedId;
        public List<Long> lockedShipIds = List.of();
        public List<Contact> targets = List.of();
    }
    public record Contact(long shipId,Vec3 pos,Vec3 vel) {}
}""")
stub(base+"guidance.aam","AamKind","public enum AamKind { IR_FOX2, SARH_FOX1, AA_IR_RADAR }")
stub(base+"guidance.aam","AamProfile","""public class AamProfile {
    private double cone = 30;
    public static AamProfile of(AamKind k){return new AamProfile();}
    public static AamProfile forRack(AamKind k,int rack){
        AamProfile p = of(k);
        if(k==AamKind.IR_FOX2) p.cone=com.yourname.radaraddon.guidance.ir.IrSeekerSpec.forRack(rack).searchHalfDeg;
        return p;
    }
    public double railHalfConeDeg(){return cone;} public double seekerRange(){return 16000;}
}""")
stub(base+"network","AirbornePylonSnap","""import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.guidance.aam.AamKind;
public class AirbornePylonSnap {
    public final int rail=2;
    private final boolean ir;
    private final BlockPos position;
    public AirbornePylonSnap(boolean ir,BlockPos position) {this.ir=ir; this.position=position;}
    public boolean irAam() {return ir;}
    public BlockPos pos() {return position;} public boolean loaded(){return true;}
    public boolean aamFamily(){return true;} public AamKind aamKind(){return ir?AamKind.IR_FOX2:AamKind.SARH_FOX1;} public byte kind(){return (byte)(ir ? 88 : 20);}
}""")
stub(base+"network","SetHudCuesPacket","""import net.minecraft.core.BlockPos;
public record SetHudCuesPacket(BlockPos seat,java.util.List<?> list,boolean b,BlockPos rack,long id,long lok,int seq,int session,int rail){}""")
stub(base+"network","RadarAddonNetwork","""public class RadarAddonNetwork {
    public static final RadarAddonNetwork INSTANCE=new RadarAddonNetwork();
    public static int sends;
    public static SetHudCuesPacket last;
    public void sendToServer(SetHudCuesPacket p){last=p; sends++;}
}""")
stub(base+"vs2","VS2ReflectionHelper","""import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;
public class VS2ReflectionHelper {
    public static final BlockPos SEAT = new BlockPos(16000000,20,32000000);
    public static Vec3 nose = new Vec3(0,0,1), origin = Vec3.ZERO;
    public static final Object OWNER = new Object(), CLIENT_SHIP = new Object();
    public static boolean present = true, clientLoaded = true;
    public static boolean isVS2Present(){return true;}
    public static Object getShipManagingPos(Level level,BlockPos pos){return present && (SEAT.equals(pos) || level.rackChunk) ? OWNER : null;}
    public static Vec3 getShipNose(Object s){return s==OWNER || s==CLIENT_SHIP ? nose : null;}
    public static Vec3 shipyardPosToWorld(Object ship,double x,double y,double z){
        if ((ship!=OWNER && ship!=CLIENT_SHIP) || x!=SEAT.getX()+.5 || y!=SEAT.getY()+.5 || z!=SEAT.getZ()+.5) return null;
        return ship==CLIENT_SHIP ? origin : origin.add(7,2,-9);
    }
}""")
hud_source = (production / "client/hmd/AirborneHmdHud.java").read_text(encoding="utf-8")
pin_start = hud_source.index("    static Vec3 visorPin(")
pin_end = hud_source.index("\n    }", pin_start) + len("\n    }")
pin_method = hud_source[pin_start:pin_end].replace("System.currentTimeMillis()", "nowMillis")
stub(base+"client.hmd","AirborneHmdHud","""import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level; import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
public class AirborneHmdHud{
    public static Vec3 liveTarget;
    public static long nowMillis;
    static Vec3 visorCenter(Minecraft mc,long id,Vec3 fallback){return liveTarget;}
    public static Vec3 radarWorldPos(Level l,BlockPos p){return com.yourname.radaraddon.vs2.VS2ReflectionHelper.origin;}
""" + pin_method + "\n}")
stub(base+"client.hmd","HudRadarScope","""import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.network.AirbornePylonSnap;
public class HudRadarScope {
    public static AirbornePylonSnap pylon;
    public static AirbornePylonSnap selectedAam(BlockPos seat){return pylon;}
    public static AirbornePylonSnap firstLoadedAam(BlockPos seat){return pylon;}
}""")
stub(base+"client.hmd","HmdSymbology","""import net.minecraft.client.gui.*; import java.util.*;
public class HmdSymbology {
    public static final int MISSILE=1,PHOS=2,AMBER=4;
    public static final List<int[]> rings=new ArrayList<>();
    public static final List<String> labels=new ArrayList<>();
    public static void drawHudRing(GuiGraphics g,int x,int y,int radius,int c){rings.add(new int[]{x,y,radius});}
    public static int withAlpha(int c,float a){return c;}
    public static void textCentered(GuiGraphics g,Font f,String s,int x,int y,int c){labels.add(s);}
    public static void line(GuiGraphics g,int a,int b,int c,int d,int color){}
}""")
stub(base+"client.hmd","HudWorldProjector","""import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3; import com.yourname.radaraddon.client.ControlCraftCameraCompat;
public class HudWorldProjector {
    public static double worldFovDeg(){return 70;}
    public static int[] projectOnScreen(Minecraft mc,Vec3 pin,int w,int h){
        Vec3 v=pin.subtract(ControlCraftCameraCompat.eye);
        if(v.z<=0) return null;
        double focalLength=h/(2*Math.tan(Math.toRadians(35)));
        double x=w*.5+v.x*focalLength/v.z, y=h*.5-v.y*focalLength/v.z;
        return x<0 || x>=w || y<0 || y>=h ? null : new int[]{(int)Math.round(x),(int)Math.round(y)};
    }
    public static int[] project(Minecraft mc,Vec3 p,int cx,int cy,int w,int h){return new int[]{0,0,0};}
}""")
stub(base+"vs2","VsPhysics","""import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level;
public class VsPhysics {
    public static net.minecraft.world.phys.Vec3 rackAxis=new net.minecraft.world.phys.Vec3(0,0,1);
    public static net.minecraft.world.phys.Vec3 directionToWorld(Object ship,net.minecraft.world.phys.Vec3 v,boolean render) {
        if (ship!=VS2ReflectionHelper.CLIENT_SHIP || !render || v.x!=1) throw new AssertionError("rack facing/render ship");
        return rackAxis;
    }
    public static net.minecraft.world.phys.Vec3 pointToWorld(Object ship,net.minecraft.world.phys.Vec3 v,boolean render) {
        var p=VS2ReflectionHelper.SEAT;
        if (ship!=VS2ReflectionHelper.CLIENT_SHIP || !render || Math.abs(v.x-(p.getX()+6.1))>1e-5
                || v.y!=p.getY() || v.z!=p.getZ()+.5) throw new AssertionError("local optical point");
        return VS2ReflectionHelper.origin.add(6.1,-.5,0);
    }

    public static long shipId(Object ship){return ship==VS2ReflectionHelper.OWNER || ship==VS2ReflectionHelper.CLIENT_SHIP ? 29 : 0;}
    public static Object loadedShipById(Level level,long id){
        return id==29 && VS2ReflectionHelper.clientLoaded ? VS2ReflectionHelper.CLIENT_SHIP : null;
    }
    public static boolean isShipyardBlock(Level level, BlockPos pos) {return VS2ReflectionHelper.SEAT.equals(pos);}
}""")
with tempfile.TemporaryDirectory() as tmp:
    src = Path(tmp) / "src"
    out = Path(tmp) / "classes"
    for name, body in stubs.items():
        target = src/name
        target.parent.mkdir(parents=True,exist_ok=True)
        target.write_text(body)
    classes = [str(path) for path in src.rglob("*.java")]
    classes += [str(production/"guidance/ir/IrSeekerSpec.java"), str(production/"fleet/FleetRackKinds.java")]
    classes += [str(production/"guidance/aam/IrCaptureRules.java"), str(production/"guidance/aam/IrCaptureDetail.java")]
    classes += [str(source_under_test), str(production/"client/hmd/AamFireGate.java"), str(production/"client/hmd/AirborneHmdHudPos.java"), str(Path(__file__).with_name("Probe.java"))]
    subprocess.run(["java","-m","jdk.compiler/com.sun.tools.javac.Main","-source","17","-target","17","-Xlint:-options","-encoding","UTF-8","-d",str(out),*classes],check=True)
    mode = "baseline" if args.baseline else "status-baseline" if args.status_baseline else "candidate"
    if args.radar_pose_baseline:
        mode = "radar-pose-baseline"
    if args.close_baseline:
        mode = "close-baseline"
    subprocess.run(["java","-cp",str(out),"com.yourname.radaraddon.client.hmd.Probe",mode],check=True)
