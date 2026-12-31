"""Exercise production camera composition with a known hull, discrete racks and a ground plane."""
from pathlib import Path
import subprocess
import tempfile
from test_eo_client_session import JAVA, P, jdk_tools, session_stubs


CRAFT = P + "testflight/craft/"
CLIENT = CRAFT + "client/"
EO = P + "client/eo/"
PHYS = "net/minecraft/world/phys/"


def main():
    src = {k: v for k, v in session_stubs().items() if k.startswith("net/minecraft/")}

    def stub(name, body):
        src[name + ".java"] = "package " + name.rsplit("/", 1)[0].replace("/", ".") + ";\n" + body

    src[PHYS + "Vec3.java"] = src[PHYS + "Vec3.java"].rstrip()[:-1] + """
        public static Vec3 directionFromRotation(float pitch,float yaw){
            double p=Math.toRadians(pitch),y=Math.toRadians(yaw);
            return new Vec3(-Math.sin(y)*Math.cos(p),-Math.sin(p),Math.cos(y)*Math.cos(p));
        }
        public Vec3 lerp(Vec3 v,double t){return add(v.subtract(this).scale(t));}
        public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}
    }"""
    stub("net/minecraft/client/Minecraft", """public class Minecraft {
        public static Minecraft getInstance(){return instance;} private static final Minecraft instance=new Minecraft();
        public Minecraft player=this,options=this,level=this; public int tickCount;
        public Minecraft getCameraType(){return this;} public boolean isFirstPerson(){return false;}
    }""")
    stub(PHYS + "AABB", """public class AABB {
        public double getXsize(){return 16;} public double getYsize(){return 6;} public double getZsize(){return 20;}
        public Vec3 getCenter(){return new Vec3(.5,.5,.5);}
    }""")
    stub(PHYS + "HitResult", """public record HitResult(Vec3 getLocation) {
        public enum Type{MISS,BLOCK} public Type getType(){return Type.BLOCK;}
    }""")
    stub("net/minecraft/world/level/ClipContext", """import net.minecraft.world.phys.Vec3;
        public record ClipContext(Vec3 start,Vec3 end,Block b,Fluid f,Object player){
            public enum Block{VISUAL} public enum Fluid{NONE}
        }""")
    stub("org/valkyrienskies/mod/common/world/RaycastUtilsKt", """
        import net.minecraft.world.level.ClipContext; import net.minecraft.world.phys.*;
        public class RaycastUtilsKt {
            public static double ground=-1000;
            public static boolean otherShip;
            public static HitResult clipIncludeShips(Object level,ClipContext ray,boolean active,long skip) {
                if(skip!=com.yourname.radaraddon.vs2.VsPhysics.id)throw new AssertionError("self must be excluded");
                var a=ray.start();var b=ray.end();
                if(otherShip)return new HitResult(a.lerp(b,.5));
                return b.y>=ground? null : new HitResult(a.lerp(b,(ground-a.y)/(b.y-a.y)));
            }
        }""")
    stub(P + "vs2/VsPhysics", """import net.minecraft.world.phys.*;
        public class VsPhysics {
            public static boolean turned;
            public static long id=1;
            public static long shipId(Object ship){return id;}
            public static AABB localBounds(Object ship){return new AABB();}
            public static Vec3 pointToWorld(Object s,Vec3 p,boolean render){
                Vec3 v=directionToWorld(s,p.subtract(new AABB().getCenter()),render);
                return turned?v.add(37,51,109):v;
            }
            public static Vec3 directionToLocal(Object s,Vec3 p,boolean render){
                assert render;
                return turned?new Vec3(.6*p.y-.8*p.z,.8*p.y+.6*p.z,p.x):p;
            }
            public static Vec3 directionToWorld(Object s,Vec3 p,boolean render){
                assert render;
                return turned?new Vec3(p.z,.6*p.x+.8*p.y,-.8*p.x+.6*p.y):p;
            }
        }""")
    stub(EO + "FlightPhotoWeapons", """import com.yourname.radaraddon.network.LaserPodRackEntry;
        public class FlightPhotoWeapons {
            public static int reads; public static LaserPodRackEntry rack;
            public static LaserPodRackEntry selected(){reads++; return rack;}
        }""")
    stub(EO + "FlightPhotoSource", """public class FlightPhotoSource {
        public static Object turret(Object mc){return null;}
    }""")
    stub(EO + "CannonSoftTrack", """public class CannonSoftTrack {
        public static double yaw(){return 2;} public static double pitch(){return -1;}
        public static void offset(double y,double p,double dt){}
    }""")
    stub(CLIENT + "CraftClient", """import net.minecraft.world.phys.Vec3;
        class CraftClient {
            static boolean focused=true; static boolean engineContext(){return focused;}
            static boolean ownsView(){return true;} static boolean flightControlActive(){return true;}
            static float yaw; static float photoYaw(){return yaw;} static Vec3 nose=new Vec3(0,0,1); static Vec3 nose(){return nose;}}""")
    stub(CLIENT + "FlightPhotoView", """class FlightPhotoView {
        static boolean active; static boolean selected(){return active;}
    }""")
    stub("com/mojang/blaze3d/platform/InputConstants", "public class InputConstants {public enum Type {KEYSYM}}")
    stub("net/minecraftforge/api/distmarker/Dist", "public enum Dist {CLIENT}")
    stub("net/minecraftforge/fml/common/Mod", """public @interface Mod {
        @interface EventBusSubscriber {enum Bus {MOD} Bus bus(); String modid(); net.minecraftforge.api.distmarker.Dist value();}
    }""")
    stub("net/minecraftforge/eventbus/api/SubscribeEvent", "public @interface SubscribeEvent {}")
    stub("net/minecraftforge/client/settings/IKeyConflictContext", """public interface IKeyConflictContext {
        boolean isActive(); boolean conflicts(IKeyConflictContext other);
    }""")
    stub("net/minecraftforge/client/settings/KeyConflictContext", """public enum KeyConflictContext {
        IN_GAME; public boolean isActive(){return true;}
    }""")
    stub("net/minecraftforge/client/event/RegisterKeyMappingsEvent", """public class RegisterKeyMappingsEvent {
        public java.util.List<Object> keys = new java.util.ArrayList<>(); public void register(Object k){keys.add(k);}
    }""")
    stub("org/lwjgl/glfw/GLFW", """public class GLFW {
        public static final int GLFW_PRESS=1,GLFW_RELEASE=0,GLFW_KEY_H=72,GLFW_KEY_PAGE_UP=266,GLFW_KEY_PAGE_DOWN=267,
            GLFW_KEY_DOWN=264,GLFW_KEY_UP=265,GLFW_KEY_LEFT=263,GLFW_KEY_RIGHT=262,GLFW_KEY_RIGHT_ALT=346,
            GLFW_KEY_W=87,GLFW_KEY_S=83,GLFW_KEY_A=65,GLFW_KEY_D=68,GLFW_KEY_Q=81,GLFW_KEY_E=69,
            GLFW_KEY_RIGHT_CONTROL=345,GLFW_KEY_DELETE=261,GLFW_KEY_I=73,GLFW_KEY_HOME=268;
    }""")
    stub("net/minecraft/client/KeyMapping", """import net.minecraftforge.client.settings.IKeyConflictContext;
        public class KeyMapping {
            public int code,clicks; public boolean modifier=true; final IKeyConflictContext context;
            public KeyMapping(String n,IKeyConflictContext c,Object type,int k,String category){code=k;context=c;}
            public Integer getKey(){return code;} public boolean isUnbound(){return code==-1;}
            public boolean isConflictContextAndModifierActive(){return context.isActive() && modifier;}
            public boolean consumeClick(){if(clicks==0)return false;clicks--;return true;}
            public void setDown(boolean down){}
        }""")
    stub(P + "client/KeyBindings", """import net.minecraft.client.KeyMapping;
        public class KeyBindings {public static final KeyMapping ARENA_HUD=new KeyMapping("",null,null,72,"");}
    """)
    stub(CLIENT + "MountProbe", PROBE)
    files = [JAVA / CLIENT / (n + ".java") for n in ("FlightPhotoMount", "FlightPhotoGimbal", "FlightPhotoMotion", "CraftKeys")]
    files += [JAVA / CRAFT / (n + ".java") for n in ("CraftFrame", "CraftMix", "CraftAim")]
    files += [JAVA / EO / (n + ".java") for n in ("EoCameraMath", "EoAngles")]
    files.append(JAVA / P / "network/LaserPodRackEntry.java")
    files.extend([Path(__file__).with_name("FlightPhotoGimbalCheck.java"),
                  Path(__file__).parent / "cannon20/tests/SeatPhotoTest.java"])
    javac, java = jdk_tools()
    with tempfile.TemporaryDirectory(prefix="photo-mount-") as folder:
        work = Path(folder)
        for name, code in src.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(code, encoding="utf-8")
        subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-d", work,
                        *files, *work.rglob("*.java")], check=True)
        subprocess.run([java, "-ea", "-cp", work, (CLIENT + "MountProbe").replace("/", ".")], check=True)


PROBE = """
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.client.eo.FlightPhotoWeapons;
import com.yourname.radaraddon.testflight.craft.CraftAim;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import com.yourname.radaraddon.vs2.VsPhysics;
import org.valkyrienskies.mod.common.world.RaycastUtilsKt;

public class MountProbe {
    static final Minecraft mc = new Minecraft();
    static final FlightPhotoMount mount = new FlightPhotoMount();
    static final FlightPhotoGimbal gimbal = new FlightPhotoGimbal();
    static void select(int x,int y,int z,int kind) {
        FlightPhotoWeapons.rack = new LaserPodRackEntry(new BlockPos(x,y,z),true,1,(byte)kind);
        mc.tickCount++;
    }
    static Vec3 frame(double dt) {
        Vec3 eye = mount.position(mc,mc,Vec3.ZERO,(float)Math.toDegrees(Math.atan2(5.72,20)),1,dt,true);
        mount.compose(gimbal,false);
        return eye;
    }
    static Vec3 sweep(int fps) {
        Vec3 p = frame(0);
        for(int i=0;i<fps;i++){
            p=frame(1.0/fps);
            assert p.z < -10 || p.y < -3 : "camera crossed the hull";
        }
        return p;
    }
    static void bindings() {
        var registry=new net.minecraftforge.client.event.RegisterKeyMappingsEvent();
        CraftKeys.keys(registry);
        var side=CraftKeys.PHOTO_SIDE;var level=CraftKeys.LEVEL;
        var arena=com.yourname.radaraddon.client.KeyBindings.ARENA_HUD;
        assert registry.keys.contains(side) && side!=level && level.code==72 && side.code==72;
        level.clicks=side.clicks=1;
        assert !CraftKeys.photoSideEvent(1) && !CraftKeys.photoSideClick() && level.consumeClick();
        FlightPhotoView.active=true;
        side.clicks=level.clicks=arena.clicks=1;
        assert CraftKeys.photoSideEvent(1) && !CraftKeys.photoSideClick();
        assert !level.consumeClick() && !arena.consumeClick();
        side.clicks=level.clicks=arena.clicks=1;
        assert !CraftKeys.photoSideEvent(2) && !level.consumeClick() && !arena.consumeClick();
        FlightPhotoView.active=false;
        level.clicks=1;
        assert !CraftKeys.photoSideEvent(2) && !level.consumeClick() : "held H leaked after leaving T";
        CraftKeys.photoSideEvent(0);
        level.clicks=1;
        assert !CraftKeys.photoSideEvent(1) && level.consumeClick() : "fresh H failed to restore level";
        FlightPhotoView.active=true;CraftClient.focused=false;side.clicks=3;
        assert !CraftKeys.photoSideEvent(1) && !CraftKeys.photoSideClick();
        CraftClient.focused=true;
        assert !CraftKeys.photoSideClick() : "stale GUI press";
        side.modifier=false;side.clicks=level.clicks=1;
        assert !CraftKeys.photoSideEvent(1) && level.consumeClick();
        side.modifier=true;
        assert !CraftKeys.photoSideClick() : "modifier changed after key release";
        side.code=74;level.clicks=arena.clicks=side.clicks=1;
        assert CraftKeys.photoSideClick() && level.consumeClick() && arena.consumeClick() : "remapped keys independent";
        side.code=-1;side.clicks=1;
        assert !CraftKeys.photoSideEvent(1) && !CraftKeys.photoSideClick();
        CraftKeys.resetControls();
        System.out.println("PASS H registration, shared clicks, key repeat, release, GUI, remap and unbind");
    }
    static void manual(int fps, boolean soft) {
        mount.reset(); select(4,0,0,46);
        CraftClient.yaw=0;
        Vec3 left=frame(0);
        var sight=new FlightPhotoGimbal();
        var view=new CraftAim();
        Vec3 target=new Vec3(0,17,-89); // pass through the yaw seam
        Vec3 offset=target.subtract(left);
        double yaw=Math.toDegrees(Math.atan2(-offset.x,offset.z));
        double pitch=Math.toDegrees(Math.atan2(-offset.y,Math.hypot(offset.x,offset.z)));
        view.set(yaw+(soft?2:0),pitch-(soft?1:0));
        sight.begin(view);
        if(soft)sight.soft(view,0,yaw,pitch);
        else sight.update(view,0,true,yaw,pitch);
        double pilot=sight.inputYaw(),free=gimbal.inputYaw();
        mount.switchSide();
        assert frame(0).distanceTo(left)<1e-9 && mount.sliding();
        Vec3 previous=left;
        for(int i=1;i<=Math.ceil(.26*fps);i++){
            Vec3 eye=frame(1./fps);
            assert mount.sliding() && eye.x<previous.x && eye.z < -10;
            assert Math.abs(eye.lengthSqr()-left.lengthSqr())<1e-7 : "boom radius changed";
            assert gimbal.inputYaw()==free : "H must not reframe the free cursor";
            Vec3 old=target.subtract(previous);
            offset=target.subtract(eye);
            yaw=Math.toDegrees(Math.atan2(-offset.x,offset.z));
            pitch=Math.toDegrees(Math.atan2(-offset.y,Math.hypot(offset.x,offset.z)));
            sight.compensateSlide(view,soft,old.x,old.y,old.z,yaw,pitch);
            if(soft)sight.soft(view,1./fps,yaw,pitch);
            else sight.update(view,1./fps,true,yaw,pitch);
            assert Math.abs(Math.IEEEremainder(view.yaw()-yaw-(soft?2:0),360))<1e-8;
            assert Math.abs(view.pitch()-pitch+(soft?1:0))<1e-8;
            if(soft)assert sight.inputYaw()==pilot : "camera correction leaked into flight control";
            previous=eye;
        }
        assert Math.abs(previous.x+left.x)<1e-8 && mount.label().equals("WING / R");
        frame(.01);assert !mount.sliding();
        mount.switchSide();Vec3 mid=frame(.13);
        assert Math.abs(mid.x)<1e-8;
        mount.switchSide();assert frame(0).distanceTo(mid)<1e-9 : "quick reversal jumped";
        frame(.13);frame(.13);
        assert mount.position(mc,mc,Vec3.ZERO,0,0,.01,false)==Vec3.ZERO;
        assert frame(0).x<0 : "same seat lost the chosen side";
        VsPhysics.id++;assert frame(0).x>0 && mount.forward()!=null : "changed aircraft retained side";
        select(0,0,0,46);mount.reset();
        Vec3 belly=frame(0);
        mount.switchSide();assert frame(0).distanceTo(belly)<1e-9;
        for(int i=0;i<Math.ceil(.26*fps);i++){
            Vec3 p=frame(1./fps);
            assert p.z < -10 || p.y < -3 : "manual slide crossed the hull from belly";
        }
        assert mount.label().equals("WING / R");
        mount.reset();assert frame(0).distanceTo(belly)<1e-9 : "seat reset retained side";
    }
    static void cardinal(String nose, int fx, int fz, int rx, int rz) {
        CraftClient.nose = new Vec3(fx,0,fz);
        Vec3 right = FlightPhotoMount.right(CraftClient.nose());
        assert right.distanceTo(new Vec3(rx,0,rz)) < 1e-7;
        for (boolean turned : new boolean[]{false,true}) {
            VsPhysics.turned = turned;
            Vec3 pivot = VsPhysics.pointToWorld(mc,new Vec3(.5,.5,.5),true);
            Vec3 side = VsPhysics.directionToWorld(mc,right,true);
            Vec3 fwd = VsPhysics.directionToWorld(mc,CraftClient.nose,true);
            for(int sign : new int[]{-1,1,0}) {
                mount.reset(); select(4*sign*rx,1,4*sign*rz,46);
                Vec3 eye = frame(0).subtract(pivot);
                double camera = eye.dot(side);
                double lat = Vec3.atCenterOf(FlightPhotoWeapons.rack.rackPos()).subtract(new Vec3(.5,.5,.5)).dot(right);
                assert lat == 4*sign;
                double span=fx==0?8:10, length=fx==0?10:8;
                assert Math.abs(camera-sign*(span+2))<1e-7 : nose+" camera "+camera+" rack "+lat;
                if(sign!=0){
                    double old=.30*span+.65;
                    double distance=Math.hypot(old,Math.hypot(1.42*length+1.3,3+.8+.09*span));
                    assert Math.abs(camera)>2*old && eye.lengthSqr()>1.5*distance*distance;
                    assert Vec3.directionFromRotation((float)gimbal.inputPitch(),(float)gimbal.inputYaw())
                        .dot(eye.subtract(side.scale(sign*.72*span)).normalize()) < -.99999 : "wing framing";
                }
                assert mount.label().equals(sign<0?"WING / L":sign>0?"WING / R":"BELLY / C");
                if (sign!=0) assert eye.dot(fwd) < -(fx==0?10:8);
                else {
                    assert Math.abs(eye.dot(fwd))<1e-7 && eye.dot(side.cross(fwd)) < -4;
                    Vec3 midway=mount.position(mc,mc,pivot.subtract(fwd.scale(20)),38,.5,.01,true);
                    assert Math.abs(midway.subtract(pivot).dot(side))<1e-7;
                }
                if (!turned && sign<0) System.out.printf(java.util.Locale.ROOT,
                    "%s lat=%.2f camera=%.2f forward=%.2f %s%n",nose,lat,camera,eye.dot(fwd),mount.label());
            }
        }
        VsPhysics.turned = false;
    }
    public static void main(String[] args) {
        bindings();
        SeatPhotoTest.run();
        FlightPhotoGimbalCheck.main(args);
        for(int fps:new int[]{30,60,144})for(boolean soft:new boolean[]{true,false})manual(fps,soft);
        System.out.println("PASS manual left/right, reversal, belly, seat, carrier, EO yaw seam, soft bias and flight cursor");
        cardinal("N",0,-1,1,0);
        cardinal("S",0,1,-1,0);
        cardinal("E",1,0,0,1);
        cardinal("W",-1,0,0,-1);
        CraftClient.nose=new Vec3(0,0,1);
        assert FlightPhotoMount.classify(-2.2,10)==0;
        assert FlightPhotoMount.classify(2.2,10)==0;
        assert FlightPhotoMount.classify(-2.21,10)==-1;
        assert FlightPhotoMount.classify(2.21,10)==1;
        for(int fps:new int[]{30,60,144}){
            mount.reset();select(4,-1,0,46);
            Vec3 l=frame(0);
            RaycastUtilsKt.otherShip=true;
            assert Math.abs(frame(0).distanceTo(Vec3.ZERO)-(.5*l.distanceTo(Vec3.ZERO)-.3))<1e-7;
            RaycastUtilsKt.otherShip=false;
            assert mount.label().equals("WING / L") && l.x>0 && l.z < -10 && l.y > 3;
            assert Math.abs(Math.tan(Math.toRadians(-gimbal.inputYaw()))*(-l.z)+l.x-.72*8)<1e-7 : "look toward the left wing";
            double leftYaw=gimbal.inputYaw();
            int before=FlightPhotoWeapons.reads;
            select(-4,-1,0,46);
            assert frame(0).distanceTo(l)<1e-8;
            Vec3 middle=frame(.31);
            assert Math.abs(middle.x)<1e-8;
            Vec3 r=sweep(fps);
            assert mount.label().equals("WING / R") && Math.abs(r.x+l.x)<1e-8 && Math.abs(r.z-l.z)<1e-6 && Math.abs(r.y-l.y)<1e-6;
            assert gimbal.inputYaw()==-leftYaw;
            assert FlightPhotoWeapons.reads==before+1;
            select(0,1,0,3);
            Vec3 b=sweep(fps);
            assert mount.label().equals("BELLY / C") && Math.abs(b.z)<1e-8 && b.y < -4 && Math.abs(b.x)<1e-8;
            assert gimbal.inputPitch()==34;
            RaycastUtilsKt.ground=-4;
            Vec3 low=frame(.01);
            assert low.y > -4 && low.y < -3 && Math.abs(low.z-b.z)<1e-8;
            RaycastUtilsKt.ground=-1000;
            mc.tickCount++; FlightPhotoWeapons.rack=null;
            assert sweep(fps).distanceTo(l)<1e-6 && mount.label().equals("WING / L");
            assert mount.position(mc,null,Vec3.ZERO,0,1,.01,true)==Vec3.ZERO && mount.forward()==null;
        }
        for(int sign:new int[]{-1,1}){
            Vec3 reference=null;
            for(int fps:new int[]{30,60,144}){
                mount.reset(); select(-sign*4,0,0,46);
                Vec3 initial=frame(0),p=initial;
                CraftClient.yaw=-sign*65;
                for(int i=0;i<fps;i++){
                    Vec3 last=p;
                    p=mount.position(mc,mc,Vec3.ZERO,i<fps/2?15:80,1,1.0/fps,true);
                    assert -sign*p.x>=10-1e-8 && Math.abs(p.lengthSqr()-initial.lengthSqr())<1e-7;
                    assert p.distanceTo(last)<8 : "boom jumped";
                    if(i==fps/2-1)assert -sign*p.x>18 : "horizontal orbit";
                }
                assert p.y>18 : "downward sight lifts camera";
                if(reference!=null)assert reference.distanceTo(p)<1e-7 : "frame dependent";
                reference=p;
                CraftClient.yaw=-sign*65.1f;
                Vec3 next=mount.position(mc,mc,Vec3.ZERO,80.1f,1,1.0/fps,true);
                assert next.distanceTo(p)>0 && next.distanceTo(p)<.15 : "small input jumped";
                CraftClient.yaw=sign*55;
                for(int i=0;i<fps;i++){
                    p=mount.position(mc,mc,Vec3.ZERO,35,1,1.0/fps,true);
                    assert -sign*p.x>=10-1e-8 : "crossed wingtip on reversed aim";
                }
            }
        }
        System.out.println("PASS production mount: wingtip margin, constant radius, pitch/yaw orbit, 22% boundary, N/S/E/W, rotated hull, clearance, fallback, 30/60/144 Hz");
    }
}
"""


if __name__ == "__main__":
    main()
