"""Run production RF diagnostics with minimal entity/NBT/logging fixtures, no scene or terrain APIs.

This verifies diagnostic bounds, freshness, identities and side effects, plus real MGS diagnostic callbacks
around a simulated detonation boundary and the actual recovery-reject/overshoot transitions. It does not
simulate Forge integration, missile flight or damage.
"""
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
JAVA = ROOT / "src/main/java"
BASE = "com.yourname.radaraddon"
stubs = {}


def stub(package, name, body):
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


stub("net.minecraft.nbt", "CompoundTag", """import java.util.*;
public class CompoundTag {
    public final Map<String,Object> data=new LinkedHashMap<>();
    public long getLong(String k){Object v=data.get(k);return v instanceof Number n?n.longValue():0;}
    public int getInt(String k){return (int)getLong(k);}
    public double getDouble(String k){Object v=data.get(k);return v instanceof Number n?n.doubleValue():0;}
    public boolean getBoolean(String k){return Boolean.TRUE.equals(data.get(k));}
    public String getString(String k){Object v=data.get(k);return v instanceof String s?s:"";}
    public boolean contains(String k){return data.containsKey(k);}
    public boolean contains(String k,int type){return type==10&&data.get(k) instanceof CompoundTag;}
    public CompoundTag getCompound(String k){Object v=data.get(k);return v instanceof CompoundTag t?t:new CompoundTag();}
    public void putLong(String k,long v){data.put(k,v);}
    public void putInt(String k,int v){data.put(k,v);}
    public void putDouble(String k,double v){data.put(k,v);}
    public void putBoolean(String k,boolean v){data.put(k,v);}
    public void putString(String k,String v){data.put(k,v);}
    public void put(String k,CompoundTag v){data.put(k,v);}
    public void remove(String k){data.remove(k);}
    public CompoundTag copy(){CompoundTag out=new CompoundTag();data.forEach((k,v)->out.data.put(k,v instanceof CompoundTag t?t.copy():v));return out;}
}
""")
stub("net.minecraft.world.level", "Level", """public class Level {
    public long now;public boolean client;
    public boolean isClientSide(){return client;}
    public long getGameTime(){return now;}
}
""")
stub("net.minecraft.server.level", "ServerLevel", "public class ServerLevel extends net.minecraft.world.level.Level {}")
stub("org.jetbrains.annotations", "Nullable", "public @interface Nullable {}")
stub("net.minecraft.world.phys", "Vec3", """public class Vec3 {
    public static final Vec3 ZERO=new Vec3(0,0,0);
    public final double x,y,z;
    public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
    public double length(){return Math.sqrt(x*x+y*y+z*z);}
    public Vec3 scale(double n){return new Vec3(x*n,y*n,z*n);}
    public Vec3 subtract(Vec3 v){return new Vec3(x-v.x,y-v.y,z-v.z);}
    public double dot(Vec3 v){return x*v.x+y*v.y+z*v.z;}
    public double distanceTo(Vec3 v){double a=x-v.x,b=y-v.y,c=z-v.z;return Math.sqrt(a*a+b*b+c*c);}
}
""")
stub("net.minecraft.world.entity", "EntityType", """public class EntityType {
    public String toShortString(){return "farmissile_1tanshe";}
}
""")
stub("net.minecraft.world.entity", "Entity", """import java.util.UUID;
import net.minecraft.nbt.CompoundTag;import net.minecraft.world.level.Level;import net.minecraft.world.phys.Vec3;
public class Entity {
    private static int nextId;
    public final int id=++nextId;
    public UUID uuid=new UUID(55,id);
    public CompoundTag tag=new CompoundTag();
    public final net.minecraft.server.level.ServerLevel world=new net.minecraft.server.level.ServerLevel();
    public Vec3 pos=Vec3.ZERO,velocity=Vec3.ZERO;
    public int tickCount;
    public int positionReads,velocityReads;
    public boolean alive=true,removed;
    public CompoundTag getPersistentData(){return tag;}
    public UUID getUUID(){return uuid;}
    public int getId(){return id;}
    public Level level(){return world;}
    public EntityType getType(){return new EntityType();}
    public Vec3 position(){positionReads++;return pos;}
    public Vec3 getDeltaMovement(){velocityReads++;return velocity;}
    public boolean isAlive(){return alive;}
    public boolean isRemoved(){return removed;}
}
""")
stub(BASE, "RadarAddonMod", """import java.util.*;
public class RadarAddonMod {
    public static final Log LOGGER=new Log();
    public static class Log {
        public boolean enabled=true;
        public net.minecraft.world.entity.Entity watch;
        public final List<Map<String,Object>> lines=new ArrayList<>();
        public final List<Object[]> warnings=new ArrayList<>();
        public boolean isInfoEnabled(){return enabled;}
        public void info(String format,Object... args){
            if(!format.startsWith("[radar-flight]"))throw new AssertionError("prefix");
            Map<String,Object> row=new LinkedHashMap<>();int i=0;
            for(String token:format.split(" "))if(token.endsWith("={}"))
                row.put(token.substring(0,token.length()-3),args[i++]);
            if(i!=args.length)throw new AssertionError("placeholder count");
            row.put("_boundaryReturned",MissileGuidanceSystem.boundaryReturned);
            if(watch!=null){
                var tag=watch.getPersistentData();
                row.put("_targetAtEmit",tag.getLong("target_ship"));
                row.put("_overshotAtEmit",tag.getBoolean(com.yourname.radaraddon.guidance.SeekerGLimit.NBT_OVERSHOOT));
                row.put("_guidedAtEmit",tag.getBoolean("radaraddon_guided"));
                row.put("_ownsAtEmit",tag.getBoolean(com.yourname.radaraddon.guidance.GuidanceContract.NBT_OWNS));
                row.put("_contractAtEmit",tag.contains(com.yourname.radaraddon.guidance.GuidanceContract.NBT_CONTRACT));
                row.put("_holdsAtEmit",com.yourname.radaraddon.flight.FlightPublisher.calls);
            }
            lines.add(row);
        }
        public void warn(String format,Object... args){
            if(!format.startsWith("[MissileDetonate]"))throw new AssertionError("legacy detonation prefix");
            warnings.add(args);
        }
    }
}
""")
stub(BASE, "AamDropSafe", 'public class AamDropSafe { public static final String NBT_AAM="radaraddon_aam_drop"; }')
stub(BASE + ".guidance", "RadarGuidanceLink", 'public class RadarGuidanceLink { public static final String NBT_KIND="radaraddon_rf_source_kind"; }')
stub(BASE + ".fleet", "FleetCruisemissileEntity", """public class FleetCruisemissileEntity extends net.minecraft.world.entity.Entity {
    public FleetRound round(){return new FleetRound();}
}
""")
stub(BASE + ".fleet", "FleetRound", "public class FleetRound { public boolean airToAir(){return false;} public boolean sam(){return false;} }")
stub(BASE + ".radar", "RadarObservation", """public final class RadarObservation {
    public final long targetId,measurementTick,sourceKey;
    public final byte captureState;
    public final float positionErrorMeters;
    public RadarObservation(long target,long tick,byte state,float error){targetId=target;measurementTick=tick;captureState=state;positionErrorMeters=error;sourceKey=91;}
}
""")
stub(BASE + ".guidance.aam", "Groundmissile2Fixture", "public class Groundmissile2Fixture extends net.minecraft.world.entity.Entity {}")

# These MGS methods are extracted unchanged. Only the unavailable actual detonation is a boundary fixture;
# diagnostic calls, their ordering, marker resolution and the legacy detonation log all execute real source.
guidance = (JAVA / "com/yourname/radaraddon/MissileGuidanceSystem.java").read_text(encoding="utf-8")
# Compile the exact production rejection block and shared marker, with their real recovery predicate.
# Contract storage names and hold() are fixtures; neither contract ownership nor flight physics is simulated.
recover_reject = method(guidance, "if (!com.yourname.radaraddon.guidance.AamRecover.allow(")
seeker = (JAVA / "com/yourname/radaraddon/guidance/SeekerGLimit.java").read_text(encoding="utf-8")
seeker_constants = []
for name in ("AI_OVERSHOOT_DEG", "PLAYER_OVERSHOOT_DEG", "NBT_AI", "NBT_OVERSHOOT"):
    declaration = re.search(r"public static final (?:double|String) " + name + r"\s*=[^;]+;", seeker)
    assert declaration is not None, "missing production seeker constant " + name
    seeker_constants.append(declaration.group(0))
seeker_methods = [method(seeker, signature) for signature in (
    "public static boolean isAi(@Nullable Entity e)",
    "public static boolean overshot(@Nullable Entity e)",
    "public static void markOvershoot(@Nullable Entity e)",
    "public static double overshootRad(boolean ai)")]
stub(BASE + ".guidance", "SeekerGLimit", """import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;import com.yourname.radaraddon.guidance.aam.AamKind;
public final class SeekerGLimit {
""" + "\n".join(seeker_constants + seeker_methods) + "\n}")
stub(BASE + ".guidance", "GuidanceContract", """public final class GuidanceContract {
    public static final String NBT_OWNS="fixture_guidance_owns",NBT_CONTRACT="fixture_guidance_contract";
}
""")
stub(BASE + ".flight", "FlightPublisher", """import net.minecraft.world.entity.Entity;
public final class FlightPublisher {
    public static int calls;public static Entity source;
    public static void hold(Entity missile){calls++;source=missile;}
    public static void reset(){calls=0;source=null;}
}
""")
extracted = [method(guidance, signature) for signature in (
    "public static void explodeNow(Entity missile, ServerLevel level)",
    "static boolean terminalBegan(Entity missile)",
    "private static void logMissileDetonate(Entity missile, String reason, Vec3 impactAim, Vec3 center,",
    "public static double distanceToHullSurface(Vec3 from, Vec3 center, double dx, double dy, double dz)",
    "public static Vec3 nearestHullPoint(Vec3 from, Vec3 center, double dx, double dy, double dz)",
    "private static String fmt(double v)")]
stub(BASE + ".munition", "MissileDetonateGate", 'public class MissileDetonateGate { public static final String NBT="fixture_gate_marker"; }')
stub(BASE + ".guidance.ir", "IrFlightDiagnostics", """import net.minecraft.world.entity.Entity;
public class IrFlightDiagnostics {
    public static int calls;
    public static Entity source;
    public static boolean started,boundaryReturned;
    public static void ended(Entity missile,boolean terminalStarted){
        calls++;source=missile;started=terminalStarted;
        boundaryReturned=com.yourname.radaraddon.MissileGuidanceSystem.boundaryReturned;
    }
    public static void reset(){calls=0;source=null;started=false;boundaryReturned=false;}
}
""")
stub(BASE + ".diag", "RadarDiagGate", "public class RadarDiagGate { public static boolean enabled; public static boolean on(){return enabled;} }")
stub(BASE + ".diag", "RadarDiagWeapons", """import net.minecraft.world.entity.Entity;
public class RadarDiagWeapons {
    public static int calls;public static double surface;
    public static void detonate(Entity missile,String reason,long shipId,double distance){calls++;surface=distance;}
}
""")
stub(BASE, "MissileGuidanceSystem", """import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
public class MissileGuidanceSystem {
    public static int mode,attempts;
    public static boolean boundaryReturned;
    public static void reset(){mode=0;attempts=0;boundaryReturned=false;}
    private static void detonateGuidedMissile(Entity missile,ServerLevel level){
        attempts++;boundaryReturned=false;
        if(mode==4)throw new IllegalStateException("fixture detonation did not return");
        if(missile!=null){
            if(mode==1)missile.getPersistentData().putBoolean("radaraddon_destruction_terminal",true);
            if(mode==2)missile.getPersistentData().putBoolean(com.yourname.radaraddon.munition.MissileDetonateGate.NBT,true);
            if(mode==3){missile.alive=false;missile.removed=true;}
        }
        boundaryReturned=true;
    }
    public static void logDetonateForTest(Entity missile,String reason,Vec3 aim,Vec3 center,
                                          double dx,double dy,double dz,long shipId){
        logMissileDetonate(missile,reason,aim,center,dx,dy,dz,shipId);
    }
    public static String recoverForTest(Entity missile,long passId,Vec3 pos,Vec3 vel,
            Vec3 impactAim,Vec3 targetVelMps,double losRad,double gateG,double losLen){
""" + recover_reject + '\nreturn "continue";\n}\n' + "\n".join(extracted) + "\n}")

# Exercise the real appended trace expression with distinct source/owner UUIDs. Never resolve owner as source.
destruction = (JAVA / "com/yourname/radaraddon/destruction/WeaponDestruction.java").read_text(encoding="utf-8")
service = (JAVA / "com/yourname/radaraddon/destruction/WeaponDestructionService.java").read_text(encoding="utf-8")
assert "UUID sourceId=source==null?null:source.getUUID();" in destruction
assert "new DestructionRequest(id,sourceId,owner," in destruction
submit = destruction.index("boolean submitted=WeaponDestructionService.get(level).submit(")
hook = destruction.index("RadarFlightDiagnostics.blastSubmitted(source,id,submitted);", submit)
assert submit < hook < destruction.index("if(submitted){", submit)
append = re.search(r'line\+=" blastId="[^;]+;', service)
assert append is not None, "native destruction trace identity hook missing"
stub(BASE + ".guidance.aam", "NativeTraceFixture", """import java.util.UUID;
public class NativeTraceFixture {
    public record Request(UUID id,UUID source,UUID owner) {}
    public static String line(Request r){String line="[weapon-destruction] blast fixture";
""" + append.group(0) + "\nreturn line;}\n}")

with tempfile.TemporaryDirectory(prefix="radar-flight-diagnostics-") as tmp:
    temp = Path(tmp)
    sources = []
    for name, body in stubs.items():
        path = temp / "src" / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body, encoding="utf-8")
        sources.append(str(path))
    sources += [str(JAVA / "com/yourname/radaraddon" / rel) for rel in (
        "guidance/aam/RadarFlightDiagnostics.java", "guidance/aam/AamKind.java", "guidance/AamRecover.java",
        "radar/AirborneCaptureState.java")]
    sources.append(str(Path(__file__).with_name("Probe.java")))
    classes = temp / "classes"
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                    "-Xlint:-options", "-encoding", "UTF-8", "-d", str(classes), *sources], check=True)
    subprocess.run(["java", "-cp", str(classes), BASE + ".guidance.aam.Probe"], check=True)
