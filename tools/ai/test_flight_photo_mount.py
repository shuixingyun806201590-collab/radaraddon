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
        public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
        public Vec3 lerp(Vec3 v,double t){return add(v.subtract(this).scale(t));}
        public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}
    }"""
    stub("net/minecraft/client/Minecraft", """public class Minecraft {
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
            public static HitResult clipIncludeShips(Object level,ClipContext ray,boolean active,long skip) {
                if(skip!=1)throw new AssertionError("self must be excluded");
                var a=ray.start();var b=ray.end();
                return b.y>=ground? null : new HitResult(a.lerp(b,(ground-a.y)/(b.y-a.y)));
            }
        }""")
    stub(P + "vs2/VsPhysics", """import net.minecraft.world.phys.*;
        public class VsPhysics {
            public static long shipId(Object ship){return 1;}
            public static AABB localBounds(Object ship){return new AABB();}
            public static Vec3 pointToWorld(Object s,Vec3 p,boolean render){return p.subtract(new AABB().getCenter());}
            public static Vec3 directionToWorld(Object s,Vec3 p,boolean render){return p;}
        }""")
    stub(P + "LaserPodRackScan", """public class LaserPodRackScan {
        public static boolean isBombKind(byte b){return b==3;}
    }""")
    stub(EO + "FlightPhotoWeapons", """import com.yourname.radaraddon.network.LaserPodRackEntry;
        public class FlightPhotoWeapons {
            public static int reads; public static LaserPodRackEntry rack;
            public static LaserPodRackEntry selected(){reads++; return rack;}
        }""")
    stub(CLIENT + "CraftClient", """import net.minecraft.world.phys.Vec3;
        class CraftClient {static Vec3 nose=new Vec3(0,0,1); static Vec3 nose(){return nose;}}""")
    stub(CLIENT + "MountProbe", PROBE)
    files = [JAVA / CLIENT / (n + ".java") for n in ("FlightPhotoMount", "FlightPhotoGimbal", "FlightPhotoMotion")]
    files += [JAVA / CRAFT / (n + ".java") for n in ("CraftFrame", "CraftMix", "CraftAim")]
    files += [JAVA / EO / (n + ".java") for n in ("EoCameraMath", "EoAngles")]
    files.append(JAVA / P / "network/LaserPodRackEntry.java")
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
import com.yourname.radaraddon.network.LaserPodRackEntry;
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
        Vec3 eye = mount.position(mc,mc,Vec3.ZERO,38,1,dt,true);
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
    public static void main(String[] args) {
        assert FlightPhotoMount.classify(-2.2,0,10,false)==0;
        assert FlightPhotoMount.classify(2.2,0,10,false)==0;
        assert FlightPhotoMount.classify(-2.21,-1,10,true)==-1;
        assert FlightPhotoMount.classify(2.21,-1,10,true)==1;
        assert FlightPhotoMount.classify(0,1,10,true)==0;
        assert FlightPhotoMount.classify(0,1,10,false)==-1;
        for(int fps:new int[]{30,60,144}){
            mount.reset();select(4,-1,0,46);
            Vec3 l=frame(0);
            assert mount.label().equals("WING / L") && l.x<0 && l.z < -10 && l.y > 3;
            assert gimbal.inputYaw() < Math.toDegrees(Math.atan2(l.x,-l.z)) : "body must project to right";
            double leftYaw=gimbal.inputYaw();
            int before=FlightPhotoWeapons.reads;
            select(-4,-1,0,46);
            assert frame(0).distanceTo(l)<1e-8;
            Vec3 middle=frame(.31);
            assert Math.abs(middle.x)<1e-8;
            Vec3 r=sweep(fps);
            assert mount.label().equals("WING / R") && Math.abs(r.x+l.x)<1e-8 && r.z==l.z && r.y==l.y;
            assert gimbal.inputYaw()==-leftYaw;
            assert FlightPhotoWeapons.reads==before+1;
            select(0,1,0,3);
            Vec3 b=sweep(fps);
            assert mount.label().equals("BELLY / C") && b.z<0 && b.z > -10 && b.y < -4 && Math.abs(b.x)<1e-8;
            assert gimbal.inputPitch()==34;
            RaycastUtilsKt.ground=-4;
            Vec3 low=frame(.01);
            assert low.y > -4 && low.y < -3 && Math.abs(low.z-b.z)<1e-8;
            RaycastUtilsKt.ground=-1000;
            mc.tickCount++; FlightPhotoWeapons.rack=null;
            assert sweep(fps).distanceTo(l)<1e-8 && mount.label().equals("WING / L");
            assert mount.position(mc,null,Vec3.ZERO,0,1,.01,true)==Vec3.ZERO && mount.forward()==null;
        }
        CraftClient.nose=new Vec3(1,0,0);
        select(0,0,6,3);
        Vec3 p=frame(0);
        assert mount.label().equals("WING / R") && p.z<0 && p.x < -8;
        System.out.println("PASS production mount: mirror, 22% boundary, nose axes, clearance, fallback, 30/60/144 Hz");
    }
}
"""


if __name__ == "__main__":
    main()
