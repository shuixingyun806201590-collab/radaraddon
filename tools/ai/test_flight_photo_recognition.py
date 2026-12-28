"""Offline JDK 17, Forge 1.20.1. Real pick/recognition/layout, Minecraft geometry and JOML.
The world, streamed ships, ray scene and drawing calls are fixtures. No radar data or network service exists.
"""
from pathlib import Path
import os
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[2]
MOD = "com.yourname.radaraddon"
BASE = ROOT / "src/main/java" / MOD.replace(".", "/")
PRODUCTION = ["client/eo/" + c for c in (
    "FlightPhotoPick", "FlightPhotoPickCone", "FlightPhotoRecognition", "FlightPhotoTvLayout",
    "RackSeekerProjection"
)] + ["eo/OpticalTargetRef", "eo/OpticalTargetKind", "eo/OpticalTuning", "radar/EoHeadAimRules", "guidance/FarOptics"]


def classpath():
    cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches"
    version = "1.20.1-47.2.0_mapped_official_1.20.1"
    forge = cache / "forge_gradle/minecraft_user_repo/net/minecraftforge/forge" / version
    jars = [forge / ("forge-" + version + ".jar")]
    for key in ("com.mojang/datafixerupper/6.0.8", "com.mojang/brigadier/1.1.8", "com.mojang/logging/1.1.1",
                "com.google.guava/guava/31.1-jre", "com.google.code.gson/gson/2.10.1", "com.mojang/authlib/4.0.43",
                "org.joml/joml/1.10.5", "it.unimi.dsi/fastutil/8.5.9", "org.slf4j/slf4j-api/2.0.1",
                "org.apache.commons/commons-lang3/3.9", "net.minecraftforge/mergetool/1.1.7"):
        path = cache / "modules-2/files-2.1" / key
        suffix = "-api" if "mergetool" in key else ""
        jars.append(next(path.glob(f"*/{path.parent.name}-{path.name}{suffix}.jar")))
    return os.pathsep.join(map(str, jars))


IMPORTS = """
import net.minecraft.world.phys.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import com.yourname.radaraddon.client.eo.*;
import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.client.worldmap.WorldMapSaClient;
import com.yourname.radaraddon.farshell.FarTargets;
import java.util.*;
"""

STUBS = {
    "net.minecraft.client.Minecraft": """
public class Minecraft {
    public Entity player=new Entity(0,Vec3.ZERO);
    public Level level=new Level();
    public Minecraft getWindow(){return this;}
    public int getGuiScaledWidth(){return 1000;}
    public int getGuiScaledHeight(){return 600;}
    public float getFrameTime(){return 1;}
    public Minecraft font=this;
    public int lineHeight=9;
    public int width(String s){return 6*s.length();}
    public static class Level extends net.minecraft.world.level.Level {
        public List<Entity> bodies=new ArrayList<>();
        public Iterable<Entity> entitiesForRendering(){return bodies;}
        public Entity getEntity(int id){for(Entity e:bodies)if(e.getId()==id)return e;return null;}
        public Level getChunkSource(){return this;}
        public boolean hasChunk(int x,int z){return !VsPhysics.pending;}
        public Level dimension(){return this;}
        public net.minecraft.resources.ResourceLocation location(){return new net.minecraft.resources.ResourceLocation("test","sky");}
    }
}""",
    "net.minecraft.world.level.Level": "public class Level {}",
    "@.farshell.FarTargets": """
public class FarTargets {
    public static Vec3 target,stop;
    public static long pick(net.minecraft.world.level.Level l,Vec3 start,Vec3 end){
        stop=end;
        return target!=null && start.distanceToSqr(target)<=start.distanceToSqr(end) ? 92L : 0L;
    }
    public static Vec3 position(net.minecraft.world.level.Level l,long id){assert id==92L;return target;}
}""",
    "net.minecraft.world.entity.Entity": """
public class Entity {
    public UUID uuid=UUID.randomUUID();
    public int id;
    public AABB box;
    public boolean ally;
    public Entity(int i,Vec3 p){id=i;box=AABB.ofSize(p,1,1,1);}
    public UUID getUUID(){return uuid;}
    public int getId(){return id;}
    public boolean isAlive(){return true;}
    public boolean isPickable(){return true;}
    public boolean isSpectator(){return false;}
    public Entity getRootVehicle(){return this;}
    public boolean isAlliedTo(Entity e){return e.ally;}
    public AABB getBoundingBox(){return box;}
}""",
    "net.minecraft.client.gui.GuiGraphics": "public class GuiGraphics {}",
    "@.entity.PeriscopeCameraEntity": "public class PeriscopeCameraEntity extends Entity {public PeriscopeCameraEntity(){super(0,Vec3.ZERO);}}",
    "@.wingman.LoyalWingmanEntity": "public class LoyalWingmanEntity extends Entity {public LoyalWingmanEntity(){super(0,Vec3.ZERO);}}",
    "@.wingman.WingmanContactRegistry": "public class WingmanContactRegistry {public static long idOf(UUID u){return 91;}}",
    "@.BreadMissileVsSafety": "public class BreadMissileVsSafety {public static boolean isVsCollider(Entity e){return false;}}",
    "@.client.worldmap.WorldMapSaClient": "public class WorldMapSaClient {public static long friend;public static boolean isFriend(long id){return id==friend;}}",
    "@.client.eo.FlightPhotoOptics": "class FlightPhotoOptics {static String mode;static String code(){return mode;}}",
    "@.testflight.craft.client.CraftClient": "public class CraftClient {public static Vec3 photoPosition(){return Vec3.ZERO;}}",
    "@.testflight.craft.client.CraftFlightHud": """
public class CraftFlightHud {
    static org.joml.Matrix4f v=new org.joml.Matrix4f(), p=new org.joml.Matrix4f().perspective((float)Math.PI/2,5f/3,.1f,6000);
    public static boolean projectPoint(Vec3 point,RackSeekerProjection r){
        return r.project(v,p,Vec3.ZERO,Vec3.ZERO,point,point.length()) && r.onScreen();
    }
}""",
    "@.client.eo.EoTgpHud": """
class EoTgpHud {
    static final int SYM=0xfff2f2f2;
    static List<String> labels=new ArrayList<>();
    static List<Integer> boxes=new ArrayList<>();
    static void box(GuiGraphics g,int l,int t,int r,int b,int c){
        assert FlightPhotoTvLayout.clear(1000,600,l-1,t-1,r+1,b+1) && c==SYM;
        boxes.add((l+r)/2);
    }
    static void text(GuiGraphics g,Minecraft f,String s,int x,int y,int c){
        assert FlightPhotoTvLayout.clearText(1000,600,x-1,y-1,x+f.width(s)+1,y+9) && c==SYM;
        assert x>644 || x+f.width(s)<356 || y>301 || y+9<299;
        labels.add(s);
    }
}""",
    "@.vs2.VsPhysics": """
public class VsPhysics {
    public static Map<Long,AABB> hulls=new LinkedHashMap<>();
    public static boolean pending;
    public static int reads;
    public static List<Object> allShips(Object l){return new ArrayList<>(hulls.keySet());}
    public static List<Object> rayShips(Object l,Vec3 a,Vec3 b){return List.of();}
    public static Object shipById(Object lvl,long id){return hulls.containsKey(id)?id:null;}
    public static Object loadedShipById(Object lvl,long id){return pending?null:shipById(lvl,id);}
    public static boolean isShipInDimension(Object lvl,Object o){return shipId(o)!=900L;}
    public static boolean isLiveLevel(Object l){return l!=null;}
    public static long shipId(Object o){return (long)o;}
    public static AABB worldBounds(Object o){++reads;return hulls.get(o);}
    public static AABB localBounds(Object o){return hulls.get(o);}
    public static Vec3 pointToLocal(Object o,Vec3 p,boolean render){return p.subtract(worldBounds(o).getCenter());}
    public static Vec3 pointToWorld(Object o,Vec3 p,boolean render){return p.add(worldBounds(o).getCenter());}
}""",
    "@.vs2.WorldShipRayHit": "public record WorldShipRayHit(long shipId,Vec3 location,boolean miss) {}",
    "@.vs2.WorldShipRayClip": """
public class WorldShipRayClip {
    public static AABB wall;
    public static int rays;
    public static WorldShipRayHit clip(Object level,Vec3 a,Vec3 b,long own) {
        ++rays;
        var hit=new WorldShipRayHit(0,b,true);
        if(wall!=null){var p=wall.clip(a,b); if(p.isPresent())hit=new WorldShipRayHit(0,p.get(),false);}
        if(!VsPhysics.pending)for(var e:VsPhysics.hulls.entrySet())if(e.getKey()!=own){
            var p=e.getValue().clip(a,hit.location());
            if(p.isPresent())hit=new WorldShipRayHit(e.getKey(),p.get(),false);
        }
        return hit;
    }
}""",
    "@.client.eo.RecognitionCheck": """
public class RecognitionCheck {
    static Minecraft mc=new Minecraft();
    static void ship(long id,double x,double y,double z){VsPhysics.hulls.put(id,AABB.ofSize(new Vec3(x,y,-z),2,2,2));}
    static void tick(int n){
        for(int i=0;i<n;i++){
            WorldShipRayClip.rays=VsPhysics.reads=0;
            FlightPhotoRecognition.tick(mc,1);
            assert WorldShipRayClip.rays<=4 && VsPhysics.reads<=240;
        }
    }
    static List<Integer> draw(){
        WorldShipRayClip.rays=VsPhysics.reads=0;
        EoTgpHud.labels.clear();EoTgpHud.boxes.clear();
        FlightPhotoRecognition.draw(new GuiGraphics(),mc,1000,600,1);
        assert WorldShipRayClip.rays==0 && VsPhysics.reads==0;
        return EoTgpHud.boxes;
    }
    public static void main(String[] args){
        ship(1,0,0,12);ship(2,0,0,5000);ship(3,500,0,5000);ship(4,-200,0,-1000);
        ship(5,100,0,500);ship(900,70,0,500);ship(7,155,90,100);ship(8,-155,90,100);
        WorldMapSaClient.friend=5;
        tick(5);
        assert draw().equals(List.of(500)) && EoTgpHud.labels.equals(List.of("5.0k"));
        FlightPhotoOptics.mode="PT";assert draw().isEmpty();
        FlightPhotoOptics.mode="SRCH";
        WorldShipRayClip.wall=AABB.ofSize(new Vec3(0,0,-250),10,10,5);
        tick(5);assert draw().isEmpty();
        WorldShipRayClip.wall=null;
        VsPhysics.pending=true;
        ship(2,120,0,4900);
        tick(5);assert draw().equals(List.of(507));
        var p=FlightPhotoPick.pick(mc,Vec3.ZERO,new Vec3(0,0,-1),1,1);
        assert p!=null && p.shipId()==2 && p.sample(mc,Vec3.ZERO,1)!=null;
        assert FlightPhotoPick.pick(mc,Vec3.ZERO,new Vec3(0,0,-1),1,4)==null;
        WorldMapSaClient.friend=2;tick(1);assert !draw().contains(507);
        FlightPhotoOptics.mode="MEM";tick(1);assert draw().isEmpty() && FlightPhotoPick.imageHints==null;
        FlightPhotoOptics.mode=null;
        VsPhysics.pending=false;VsPhysics.hulls.clear();
        for(int i=0;i<24;i++)ship(10+i,(i%8-3.5)*220,(i/8-1)*180,1000);
        tick(1);assert draw().size()==4;
        tick(4);assert draw().size()==16;
        assert EoTgpHud.labels.size()==16;
        FlightPhotoRecognition.clear();assert draw().isEmpty() && FlightPhotoPick.imageHints==null;
        VsPhysics.hulls.clear();
        for(int i=0;i<500;i++)ship(100+i,50,0,-50);
        ship(999,0,0,120);
        tick(10);assert draw().isEmpty();
        tick(1);assert draw().equals(List.of(500));
        mc.level=new Minecraft.Level();VsPhysics.hulls.clear();
        var e=new Entity(3,new Vec3(0,0,-100));mc.level.bodies.add(e);
        tick(1);assert draw().equals(List.of(500));
        e.uuid=UUID.randomUUID();tick(1);assert draw().isEmpty();
        e.ally=true;tick(5);assert draw().isEmpty();
        mc.level=null;tick(1);assert FlightPhotoPick.imageHints==null;
        mc.level=new Minecraft.Level();
        FarTargets.target=new Vec3(0,0,-4500);
        var far=FlightPhotoPick.pick(mc,Vec3.ZERO,new Vec3(0,0,-1),1,10);
        assert far!=null && far.area() && far.point().equals(FarTargets.target);
        WorldShipRayClip.wall=AABB.ofSize(new Vec3(0,0,-250),10,10,5);
        var blocked=FlightPhotoPick.pick(mc,Vec3.ZERO,new Vec3(0,0,-1),1,10);
        assert blocked!=null && blocked.area() && blocked.point().equals(FarTargets.stop) && FarTargets.stop.z>-250;
        WorldShipRayClip.wall=null; FarTargets.target=null;
        System.out.println("PASS image range, independent 5 km cue, IFF, occlusion, memory, 16 boxes, budget, UI, teardown, 10x far and blocked cues");
    }
}"""
}


def test_recognition():
    with tempfile.TemporaryDirectory(prefix="photo-tv-") as folder:
        root = Path(folder)
        for key, body in STUBS.items():
            package, name = key.replace("@", MOD).rsplit(".", 1)
            file = root / package.replace(".", "/") / (name + ".java")
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_text("package " + package + ";\n" + IMPORTS + body, encoding="utf-8")
        cp = classpath()
        files = [BASE / (s + ".java") for s in PRODUCTION]
        subprocess.run(["javac", "-encoding", "UTF-8", "-proc:none", "-d", root, "-cp", cp,
                        *files, *root.rglob("*.java")], check=True)
        subprocess.run(["java", "-ea", "-cp", str(root) + os.pathsep + cp,
                        MOD + ".client.eo.RecognitionCheck"], check=True)


if __name__ == "__main__":
    test_recognition()
