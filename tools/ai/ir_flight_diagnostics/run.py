"""Compile and run the real bounded IR diagnostics and cleanup entry points against deterministic API fixtures.

No Forge runtime or missile hit simulation. The fixtures intentionally provide no ship, terrain or scene APIs.
"""
from pathlib import Path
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
    private final Map<String,Object> data = new HashMap<>();
    public int writes, reads;
    public long getLong(String key) { reads++; Object v=data.get(key); return v instanceof Number n?n.longValue():0; }
    public int getInt(String key) { reads++; Object v=data.get(key); return v instanceof Number n?n.intValue():0; }
    public boolean getBoolean(String key) { reads++; return Boolean.TRUE.equals(data.get(key)); }
    public void putLong(String key,long value) { writes++; data.put(key,value); }
    public void putInt(String key,int value) { writes++; data.put(key,value); }
    public void putBoolean(String key,boolean value) { writes++; data.put(key,value); }
    public void remove(String key) { writes++; data.remove(key); }
}
""")
stub("net.minecraft.world.phys", "Vec3", """public class Vec3 {
    public static final Vec3 ZERO=new Vec3(0,0,0);
    public final double x,y,z;
    public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
    public double lengthSqr(){return x*x+y*y+z*z;}
    public double length(){return Math.sqrt(lengthSqr());}
    public Vec3 normalize(){double n=length();return n<1e-12?ZERO:new Vec3(x/n,y/n,z/n);}
    public double dot(Vec3 v){return x*v.x+y*v.y+z*v.z;}
}
""")
stub("net.minecraft.world.level", "Level", """public class Level {
    public boolean client;
    public long now;
    public int timeReads;
    public boolean isClientSide(){return client;}
    public long getGameTime(){timeReads++;return now;}
}
""")
stub("net.minecraft.server.level", "ServerLevel", "public class ServerLevel extends net.minecraft.world.level.Level {}")
stub("net.minecraft.world.entity", "Entity", """import java.util.UUID;
import net.minecraft.nbt.CompoundTag; import net.minecraft.world.level.Level;
public class Entity {
    private static int nextId;
    public final int id=++nextId;
    public final UUID uuid=new UUID(1,id);
    public final CompoundTag tag=new CompoundTag();
    public final net.minecraft.server.level.ServerLevel world=new net.minecraft.server.level.ServerLevel();
    public int tickCount, heavyReads;
    public boolean alive=true, removed, forbidHeavyReads;
    private void read(){heavyReads++;if(forbidHeavyReads)throw new AssertionError("unexpected entity/world lookup");}
    public CompoundTag getPersistentData(){return tag;}
    public UUID getUUID(){read();return uuid;}
    public int getId(){read();return id;}
    public Level level(){read();return world;}
    public boolean isAlive(){read();return alive;}
    public boolean isRemoved(){read();return removed;}
}
""")
stub(BASE, "RadarAddonMod", """import java.util.*;
public class RadarAddonMod {
    public static final String MOD_ID="radaraddon";
    public static final Log LOGGER=new Log();
    public static class Log {
        public boolean infoEnabled=true,debugEnabled;
        public final List<Map<String,Object>> info=new ArrayList<>(),debug=new ArrayList<>();
        public boolean isInfoEnabled(){return infoEnabled;}
        public boolean isDebugEnabled(){return debugEnabled;}
        public void info(String format,Object...args){if(infoEnabled)info.add(values(format,args));}
        public void debug(String format,Object...args){if(debugEnabled)debug.add(values(format,args));}
        private Map<String,Object> values(String format,Object[] args){
            if(!format.startsWith("[ir-flight]"))throw new AssertionError("prefix");
            Map<String,Object> row=new LinkedHashMap<>();
            int i=0;
            for(String token:format.split(" "))
                if(token.endsWith("={}"))row.put(token.substring(0,token.length()-3),args[i++]);
            if(i!=args.length)throw new AssertionError("placeholder mismatch "+format+" count "+i+"/"+args.length);
            return row;
        }
    }
}
""")
stub(BASE + ".guidance.aam", "IrLaunchCueService", """public class IrLaunchCueService {
    public static final String NBT_SHOT="radaraddon_ir_shot";
}
""")
stub(BASE + ".guidance.ir", "IrSeekerFlight", """public class IrSeekerFlight {
    public static final String NBT_CUE_SHIP="radaraddon_irs_cue_ship";
}
""")
stub(BASE + ".guidance.ir", "IrHeatSource", "public class IrHeatSource {}")
stub(BASE + ".munition", "MissileDetonateGate", "public class MissileDetonateGate { public static final String NBT=\"fixture_gate_marker\"; }")
stub(BASE + ".guidance.aam", "RadarFlightDiagnostics", """public class RadarFlightDiagnostics {
    public static void ended(net.minecraft.world.entity.Entity missile, boolean terminalStarted) {}
}
""")
# The normal production entry and terminal marker reader are real source, with only the detonation boundary simulated.
guidance = (JAVA / "com/yourname/radaraddon/MissileGuidanceSystem.java").read_text(encoding="utf-8")
explode = method(guidance, "public static void explodeNow(Entity missile, ServerLevel level)")
terminal = method(guidance, "static boolean terminalBegan(Entity missile)")
stub(BASE, "MissileGuidanceSystem", """import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;
public class MissileGuidanceSystem {
    public static int mode, attempts;
    private static void detonateGuidedMissile(Entity missile, ServerLevel level){
        attempts++;
        if(missile==null)return;
        if(mode==1)missile.getPersistentData().putBoolean("radaraddon_destruction_terminal",true);
        if(mode==2)missile.getPersistentData().putBoolean(com.yourname.radaraddon.munition.MissileDetonateGate.NBT,true);
        if(mode==3){missile.alive=false;missile.removed=true;}
    }
""" + explode + "\n" + terminal + "\n}")
stub(BASE + ".guidance.ir", "IrSeekerLogic", """import net.minecraft.world.phys.Vec3;
public class IrSeekerLogic {
    public static double angleDeg(Vec3 a,Vec3 b){
        if(a==null||b==null||a.lengthSqr()<1e-12||b.lengthSqr()<1e-12)return 180;
        return Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,a.normalize().dot(b.normalize())))));
    }
}
""")
for name in ("IrRackSeeker", "IrScanBudget", "IrSceneShips"):
    stub(BASE + ".guidance.ir", name, "public class " + name + " { public static void clear(){} }")
stub("net.minecraftforge.event.level", "LevelEvent", "public class LevelEvent { public static class Unload {} }")
stub("net.minecraftforge.event.server", "ServerStoppingEvent", "public class ServerStoppingEvent {}")
stub("net.minecraftforge.eventbus.api", "SubscribeEvent", "public @interface SubscribeEvent {}")
stub("net.minecraftforge.fml.common", "Mod", """public @interface Mod {
    @interface EventBusSubscriber { String modid(); Bus bus(); enum Bus { FORGE } }
}
""")

with tempfile.TemporaryDirectory(prefix="ir-flight-diagnostics-") as tmp:
    temp = Path(tmp)
    sources = []
    for name, body in stubs.items():
        path = temp / "src" / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body, encoding="utf-8")
        sources.append(str(path))
    package = JAVA / "com/yourname/radaraddon/guidance"
    sources += [str(package / rel) for rel in (
        "ir/IrFlightDiagnostics.java", "ir/IrFlightDiagState.java", "ir/IrSeekerState.java",
        "ir/IrSeekerStep.java", "aam/IrShotTrace.java", "aam/IrShotTraceLine.java")]
    sources.append(str(Path(__file__).with_name("Probe.java")))
    classes = temp / "classes"
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                    "-Xlint:-options", "-encoding", "UTF-8", "-d", str(classes), *sources], check=True)
    subprocess.run(["java", "-cp", str(classes), BASE + ".guidance.ir.Probe"], check=True)
