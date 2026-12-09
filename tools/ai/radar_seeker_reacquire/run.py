"""Exercise actual RF track classes and extracted production launch-loss entry points.

The RF query boundary is deterministic: these checks validate scheduling, lifetime,
capture, and MGS early-return behavior; they do not simulate Forge, RF propagation,
flight physics, or missile hits. --baseline substitutes the two unmodified source
files at a chosen checkout while keeping the same test and dependency fixtures.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
JAVA = ROOT / "src/main/java"
PKG = "com.yourname.radaraddon"
parser = argparse.ArgumentParser()
parser.add_argument("--baseline", type=Path)
args = parser.parse_args()
source_root = (args.baseline / "src/main/java") if args.baseline else JAVA
stubs = {}


def put(package, name, body):
    stubs[package.replace(".", "/") + "/" + name + ".java"] = "package " + package + ";\n" + body


def method(source, signature):
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 0
    for i in range(opening, len(source)):
        depth += (source[i] == "{") - (source[i] == "}")
        if depth == 0:
            return source[start:i + 1]
    raise AssertionError("unterminated method " + signature)


put("net.minecraft.nbt", "CompoundTag", """import java.util.*;
public class CompoundTag {
 private final Map<String,Object> data=new HashMap<>();
 public int getInt(String k){return (int)getLong(k);}
 public long getLong(String k){Object v=data.get(k);return v instanceof Number n?n.longValue():0;}
 public short getShort(String k){return (short)getLong(k);}
 public boolean getBoolean(String k){return Boolean.TRUE.equals(data.get(k));}
 public String getString(String k){Object v=data.get(k);return v instanceof String s?s:"";}
 public boolean contains(String k){return data.containsKey(k);}
 public void putInt(String k,int v){data.put(k,v);}
 public void putLong(String k,long v){data.put(k,v);}
 public void putShort(String k,short v){data.put(k,v);}
 public void putBoolean(String k,boolean v){data.put(k,v);}
 public void putString(String k,String v){data.put(k,v);}
 public void remove(String k){data.remove(k);}
}
""")
put("net.minecraft.world.phys", "Vec3", """public class Vec3 {
 public static final Vec3 ZERO=new Vec3(0,0,0);
 public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public double lengthSqr(){return x*x+y*y+z*z;}
 public double length(){return Math.sqrt(lengthSqr());}
 public Vec3 scale(double a){return new Vec3(a*x,a*y,a*z);}
 public Vec3 normalize(){double n=length();return n<1e-12?ZERO:scale(1/n);}
}
""")
put("net.minecraft.world.level", "Level", "public class Level {public long now; public long getGameTime(){return now;}}")
put("net.minecraft.server.level", "ServerLevel", "public class ServerLevel extends net.minecraft.world.level.Level {public boolean live=true;}")
put("net.minecraft.resources", "ResourceKey", "public class ResourceKey<T> {}")
put("net.minecraft.world.entity", "Entity", """import java.util.*;
import net.minecraft.world.phys.Vec3; import net.minecraft.nbt.CompoundTag;
public class Entity {
 public final UUID uuid=UUID.randomUUID(); public final CompoundTag tag=new CompoundTag();
 public final net.minecraft.server.level.ServerLevel world=new net.minecraft.server.level.ServerLevel();
 public Vec3 pos=new Vec3(10,200,0),vel=new Vec3(5,0,0),look=new Vec3(1,0,0),bore=new Vec3(1,0,0);
 public boolean dud,freefall,safe,overshot,committed; public int kind=3,tickCount=300;
 public long own=99; public boolean alive=true;
 public UUID getUUID(){return uuid;} public CompoundTag getPersistentData(){return tag;}
 public Vec3 getLookAngle(){return look;} public boolean isAlive(){return alive;}
 public net.minecraft.world.level.Level level(){return world;}
}
""")
put(PKG, "AamDropSafe", """public class AamDropSafe {
 public static boolean isDud(net.minecraft.world.entity.Entity e){return e.dud;}
 public static boolean inFreefall(net.minecraft.world.entity.Entity e){return e.freefall;}
 public static boolean suppressProximity(net.minecraft.world.entity.Entity e){return e.safe;}
 public static net.minecraft.world.phys.Vec3 getLaunchDir(net.minecraft.world.entity.Entity e){return e.bore;}
 public static int freefallTicks(net.minecraft.world.entity.Entity e){return 10;}
}
""")
put(PKG, "BreadMissileVsSafety", """public class BreadMissileVsSafety {
 public static boolean isSameAsLaunchShip(net.minecraft.world.entity.Entity e,long id){return id!=0&&id==e.own;}
}
""")
put(PKG + ".flight", "MunitionKinematics", """public class MunitionKinematics {
 public static net.minecraft.world.phys.Vec3 worldPos(net.minecraft.world.entity.Entity e){return e.pos;}
 public static net.minecraft.world.phys.Vec3 worldDelta(net.minecraft.world.entity.Entity e){return e.vel;}
}
""")
put(PKG + ".flight", "FlightPublisher", """public class FlightPublisher {
 public static int holds;
 public static void hold(net.minecraft.world.entity.Entity e){holds++;}
}
""")
put(PKG + ".vs2", "VS2ReflectionHelper", """public class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return l.live;}
}
""")
put(PKG + ".guidance", "SeekerGLimit", """public class SeekerGLimit {
 public static boolean overshot(net.minecraft.world.entity.Entity e){return e.overshot;}
}
""")
put(PKG + ".guidance", "SeekerBrain", """public class SeekerBrain {
 public static boolean enabled(){return true;}
 public static net.minecraft.world.phys.Vec3 gimbalWorldDir(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 f){return f;}
 public static void noteRf(net.minecraft.world.entity.Entity e,boolean seen){MissileSeekerRuntime.get(e.getUUID()).lastRfSeen=seen;}
}
""")
put(PKG + ".guidance.aam", "CountermeasureCloud", """public class CountermeasureCloud {
 public static boolean isCommitted(net.minecraft.world.entity.Entity e){return e.committed;}
}
""")
put(PKG + ".guidance.aam", "RadarFlightDiagnostics", """public class RadarFlightDiagnostics {
 public static void waiting(net.minecraft.world.entity.Entity e,String reason,long target){}
}
""")
put(PKG + ".guidance.aam", "AamKind", """public enum AamKind { NONE,SARH_FOX1,ARH_FOX3_MED,ARH_FOX3_FAR,IR_FOX2,VLS_SAM,AA_IR_RADAR;
 public static int fromCalls;
 public static AamKind fromEntity(net.minecraft.world.entity.Entity e){
  fromCalls++;if(isVlsMunitionName(e.getClass().getName())){e.tag.remove("radaraddon_aam_kind");return NONE;}
  return values()[e.kind];
 }
 public boolean isRadar(){return this==SARH_FOX1||this==ARH_FOX3_MED||this==ARH_FOX3_FAR;}
""" + method((JAVA / "com/yourname/radaraddon/guidance/aam/AamKind.java").read_text(),
             "public static boolean isVlsMunitionName(") + "\n}")
put(PKG + ".guidance.aam", "AamProfile", """public record AamProfile(AamKind kind) {
 public static AamProfile of(AamKind k){return new AamProfile(k);}
 public boolean isRadar(){return kind.isRadar();}
 public boolean requiresIllumination(){return kind==AamKind.SARH_FOX1;}
 public double seekerHalfConeDeg(){return 16;}
 public double seekerRange(){return 16000;}
}
""")
put(PKG + ".sensor", "RadarSpan", """public class RadarSpan {
 public long measurementTick; public float pd=.95f,positionErrorMeters=.5f,velocityErrorMps=.2f;
 public double cx=400,cy=200,cz=0,vx,vy,vz,margin=3; public boolean pdPass=true;
 public RadarSpan(long tick){measurementTick=tick;}
}
""")
put(PKG + ".sensor", "RadarFrame", """public class RadarFrame {
 public final long id; public final RadarSpan span;
 public RadarFrame(long id,RadarSpan span){this.id=id;this.span=span;}
 public RadarSpan spanOf(long target){return target==id?span:null;}
}
""")
put(PKG + ".radar", "SensorScanOps", """import com.yourname.radaraddon.sensor.*;
import net.minecraft.world.phys.Vec3; import net.minecraft.server.level.ServerLevel;
public class SensorScanOps {
 public static RadarFrame frame; public static int queries; public static long lastTarget;
 public static Vec3 lastVelocity,lastDirection; public static double lastCone,lastRange;
 public static RadarFrame seekerFrame(ServerLevel l,net.minecraft.world.entity.Entity e,Vec3 p,Vec3 v,Vec3 d,double c,double r,long t){
  queries++;lastTarget=t;lastVelocity=v;lastDirection=d;lastCone=c;lastRange=r;return frame;
 }
}
""")
put(PKG, "ActiveMissileIndex", """public class ActiveMissileIndex {
 public static void remove(net.minecraft.server.level.ServerLevel l,java.util.UUID id){}
}
""")

link = (source_root / "com/yourname/radaraddon/guidance/RadarGuidanceLink.java").read_text()
names = ["boolean bound", "boolean managed", "RadarObservation effective", "SharedTargetPredictSnap prediction",
         "long seekerKey", "RadarObservation observeSeeker", "Vec3 position", "Vec3 velocity"]
for optional in ("boolean canReacquireActive", "RadarObservation reacquireActive"):
    if "public static " + optional in link:
        names.append(optional)
put(PKG + ".guidance", "RadarGuidanceLink", """import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel; import net.minecraft.world.entity.Entity; import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.*; import com.yourname.radaraddon.radar.*;
import com.yourname.radaraddon.sensor.*; import com.yourname.radaraddon.guidance.aam.*;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
public class RadarGuidanceLink {
 public static final String NBT_KIND="radaraddon_rf_source_kind";
 private static final String NBT_TARGET="radaraddon_rf_source_target";
 public static RadarObservation platform(ServerLevel l,Entity e,long t){return null;}
""" + "\n".join(method(link, "public static " + name) for name in names) + "\n}")

mgs = (source_root / "com/yourname/radaraddon/MissileGuidanceSystem.java").read_text()
opening = mgs.index("            boolean measuredRf = RadarGuidanceLink.managed(missile);")
ending = mgs.index("            Vec3 centerPos = snap.center();", opening)
loss_flow = mgs[opening:ending]
put(PKG, "MgsFlowFixture", """import java.util.*;
import net.minecraft.world.phys.Vec3; import net.minecraft.server.level.ServerLevel; import net.minecraft.world.entity.Entity;
import com.yourname.radaraddon.guidance.*;
public class MgsFlowFixture {
 private static final int ARM_LOST_KEEP_TICKS=200;
 private static final Map<UUID,MissileTrackSnap> TRACK_DATA=new HashMap<>();
 private static final Map<UUID,Vec3> SMOOTH_TARGET_VEL=new HashMap<>(), PREV_TARGET_VEL_MPS=new HashMap<>();
 private static final Set<UUID> tracked=new HashSet<>();
 public static void register(Entity e,long target){tracked.add(e.getUUID());TRACK_DATA.put(e.getUUID(),new MissileTrackSnap(null,target,"farmissile1tanshe",0,0));}
 public static boolean attached(Entity e){return tracked.contains(e.getUUID());}
 public static int lost(Entity e){MissileTrackSnap s=TRACK_DATA.get(e.getUUID());return s==null?-1:s.lostTicks();}
 private static SharedTargetPredictSnap resolveTargetPrediction(ServerLevel l,Entity e,long track,long target){return RadarGuidanceLink.prediction(l,e,target);}
 public static SharedTargetPredictSnap tick(Entity missile,long target){
  Iterator<UUID> it=tracked.iterator();
  while(it.hasNext()){
   UUID uuid=it.next();if(!uuid.equals(missile.getUUID()))continue;
   ServerLevel level=(ServerLevel)missile.level(); MissileTrackSnap track=TRACK_DATA.get(uuid);
   int fadongji=track.fadongji()+1, lostTicks=track.lostTicks();
   MissileSeekerRuntime runtime=MissileSeekerRuntime.get(uuid);
   track=new MissileTrackSnap(track.dimension(),track.shipId(),track.className(),fadongji,0);TRACK_DATA.put(uuid,track);
   final long shipIdFinal=target,trackIdFinal=0;
""" + loss_flow + """
   return snap;
  }
  return null;
 }
}
""")

copy_names = ["radar/" + n for n in ("AirborneTrackFile", "AirborneTrackSlot", "AirborneTrackQuality",
              "AirborneRadarProfile", "AirborneCaptureState", "RadarObservation")]
copy_names += ["guidance/MissileSeekerRuntime", "guidance/SeekerPhase", "guidance/SharedTargetPredictSnap", "MissileTrackSnap"]
for name in copy_names:
    path = "com/yourname/radaraddon/" + name + ".java"
    stubs[path] = (JAVA / path).read_text()
stubs["Probe.java"] = (Path(__file__).with_name("Probe.java")).read_text()
with tempfile.TemporaryDirectory(prefix="radar-reacquire-") as tmp:
    build = Path(tmp)
    for name, content in stubs.items():
        path = build / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
    sources = [str(build / name) for name in stubs]
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-d", str(build / "classes"), *sources], check=True)
    subprocess.run(["java", "-cp", str(build / "classes"), "Probe"], check=True)
