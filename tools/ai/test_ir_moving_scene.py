#!/usr/bin/env python3
"""Run the production IR scene, VS cache, and rack judge against moving Minecraft/VS boundaries."""
import argparse
from pathlib import Path
import subprocess
import tempfile
from test_ir_seeker_r2 import STUBS as COMMON_STUBS

LOCAL = Path(__file__).resolve().parent
P = "com.yourname.radaraddon."
MC = "net.minecraft."
PHY = MC + "world.phys."
SERVER = MC + "server.level."
VS = P + "vs2."
AAM = P + "guidance.aam."
CMP = P + "campaign."
ENT = MC + "world.entity."
STUBS = dict(COMMON_STUBS)


def stub(name, declaration):
    package, _, short = name.rpartition(".")
    STUBS[name.replace(".", "/") + ".java"] = (
        f"package {package};\nimport java.util.*;\n"
        "import net.minecraft.server.level.ServerLevel;\nimport net.minecraft.world.phys.*;\n"
        "import net.minecraft.world.level.Level;\nimport net.minecraft.core.BlockPos;\n"
        "import net.minecraft.resources.ResourceKey;\nimport java.lang.reflect.Method;\n"
        f"public {declaration.replace('$', short)}\n"
    )


vec = "net/minecraft/world/phys/Vec3.java"
STUBS[vec] = STUBS[vec].replace("public Vec3 normalize()", """
 public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return ZERO;}
 public double distanceToSqr(Vec3 p){return subtract(p).lengthSqr();}
 public Vec3 normalize()""")
stub("org.jetbrains.annotations.Nullable", "@interface $ {}")
stub(MC+"resources.ResourceKey", "class $<T> {}")
stub(MC+"world.level.Level", """class $ {
    private final ResourceKey<Level> dim = new ResourceKey<>();
    public ResourceKey<Level> dimension(){return dim;}
}""")
stub(MC+"core.BlockPos", """class $ { public static BlockPos containing(Vec3 p){return new BlockPos();}
    public long asLong(){return 7;} public String toShortString(){return "rack";} public double distSqr(BlockPos p){return 0;}
    public int getX(){return 0;} public int getY(){return 0;} public int getZ(){return 0;} }""")
stub(PHY+"AABB", """class $ { public AABB(Vec3 a, Vec3 b){} public AABB inflate(double pad){return this;}
    public double getXsize(){return 12;} public double getYsize(){return 8;} public double getZsize(){return 16;} }""")
stub(MC+"world.level.levelgen.Heightmap", "class $ { public enum Types { MOTION_BLOCKING_NO_LEAVES } }")
stub(SERVER+"ServerLevel", """class $ extends Level { public boolean terrain=true; public long tick; public long getGameTime(){return tick;}
    public boolean isRaining(){return true;} public int getSeaLevel(){return 63;}
    public List<Object> getLoadedShips(){
        com.yourname.radaraddon.vs2.VsPhysics.loadedReads++;
        return com.yourname.radaraddon.vs2.VsPhysics.members.stream().filter(h -> h.loaded).map(h -> (Object)h).toList();
    }
    public ServerLevel getChunkSource(){return this;}
    public ServerLevel getChunkNow(int x,int z){return terrain?this:null;}
    public int getHeight(Object type,int x,int z){if((x|z)>>>4!=0)throw new AssertionError();return 62;}
    public <T> List<T> getEntitiesOfClass(Class<T> c,AABB box,java.util.function.Predicate<T> predicate){return List.of();}
}""")
stub(ENT+"Entity", "class $ { public int tickCount; }")
stub(ENT+"LivingEntity", """class $ extends Entity {
    public boolean isAlive(){return true;} public boolean isSpectator(){return false;} public UUID getUUID(){return null;}
    public Vec3 position(){return Vec3.ZERO;} public float getBbHeight(){return 1;} public float getBbWidth(){return 1;}
    public boolean isFallFlying(){return false;} public boolean onGround(){return true;}
    public Vec3 getDeltaMovement(){return Vec3.ZERO;} public boolean isOnFire(){return false;} }""")
stub(ENT+"player.Player", """class $ extends net.minecraft.world.entity.LivingEntity {
    public Abilities getAbilities(){return new Abilities();} public static class Abilities { public boolean flying; } }""")
stub(VS+"VsPhysics", """class $ {
    public static class Hull {
        public final long id; public final ResourceKey<Level> dim; public boolean loaded = true;
        public Vec3 position = Vec3.ZERO, velocity = Vec3.ZERO;
        public Hull(long id, ResourceKey<Level> dim){this.id=id;this.dim=dim;}
    }
    public static List<Hull> members = List.of();
    public static List<Object> allShips(Level l){return new ArrayList<>(members);}
    public static List<Object> loadedShips(Level l){
        loadedReads++;
        return members.stream().filter(h -> h.dim == l.dimension() && h.loaded).map(h -> (Object)h).toList();
    }
    public static String levelDimension(Level l){return l.dimension().toString();}
    public static String shipDimension(Object ship){return ((Hull)ship).dim.toString();}
    public static int loadedReads, widthReads, velocityReads;
    public static Vec3 linearVelocity(Object ship){velocityReads++;return ((Hull)ship).velocity;}
    public static Object loadedShipById(Level l,long id){return members.stream()
        .filter(h -> h.id == id && h.dim == l.dimension() && h.loaded).findFirst().orElse(null);}
    public static long shipId(Object ship){return ship instanceof Hull h ? h.id : 0;}
    public static Vec3 worldPos(Object ship){return ((Hull)ship).position;}
    public static AABB worldBounds(Object ship){widthReads++;return new AABB(Vec3.ZERO, Vec3.ZERO);}
    public static AABB localBounds(Object ship){return null;}
    public static Object entityShip(Object e){return null;}
}""")
stub(VS+"VS2ReflectionHelper", """class $ {
    static final Map<Class<?>,Method> SW_GET_LOADED_SHIPS = new HashMap<>();
    public static Object invokeShipObjectWorld(Level level){return level;}
    public static boolean isLiveMinecraftLevel(Level level){return level != null;}
    public static boolean isVS2Present(){return true;}
    public static Object getShipManagingPos(Level l,BlockPos p){return VsPhysics.loadedShipById(l,7);}
    public static List<Object> getAllShips(Level l){return VsPhysics.allShips(l);}
    public static long getShipId(Object h){return VsPhysics.shipId(h);}
    public static Vec3 getShipPos(Object h){return VsPhysics.worldPos(h);}
    public static Vec3 getShipNose(Object h){return new Vec3(0,0,1);}
    public static Vec3 getShipVelocity(Object h){return ((VsPhysics.Hull)h).velocity;}
    public static AABB getShipAABB(Object h){return VsPhysics.worldBounds(h);}
    public static AABB getShipyardAABB(Object h){return null;}
    public static Object getShipById(Level l,long id){return VsPhysics.loadedShipById(l,id);}
    public static Object shipManaging(Level l,BlockPos p){return null;}
    public static Vec3 shipyardPosToWorld(Object h,double x,double y,double z){return null;}
}""")
stub(SERVER+"ServerPlayer","class $ { public UUID getUUID(){return null;} }")
stub(P+"bread.procedures.RackVsLaunch","""class $ { public static Vec3 origin, bore = new Vec3(0,0,1);
    public static Vec3 opticalOrigin(Level l,BlockPos p){return origin;}
    public static Vec3 seekerBoresight(Level l,double x,double y,double z){return bore;} }""")
stub(P+"sensor.AirframeGraph", """class $ {public static final long[] NONE = new long[0];
    public static boolean contains(long[] group,long id){ for(long member:group) if(member==id) return true; return false;} }""")
stub(P+"radar.OwnAirframe", """class $ { public static long[] members(Level l,long own){
    return own==7 ? new long[]{7,8} : new long[]{own};} }""")
stub(P+"IffRegistry","class $ {public static long friendId; public static boolean isFriend(Level l,long a,long b){return b==friendId || b>=100;}}")
stub(P+"RadarAddonMod","""class $ {public static Logger LOGGER = new Logger();
    public static class Logger {public void debug(String m,Object... args){}} }""")
stub(AAM+"IrShotTrace","class $ {public static void note(long id,String key,String value){}}")
stub(VS+"ShipScanResult","class $ { public ShipScanResult(long id,Vec3 p,Vec3 v,double x,double y,double z,double d){} }")
for rel, method in [("radar.SensorAiLease","release"),("ai.AiRadarEvade","releaseShip"),
                    ("ai.AiRwrSense","releaseShip"),("munitions.AiCombatMass","clear")]:
    stub(P+rel,f"class $ {{ public static void {method}(long id){{}} }}")
stub(P+"BreadMissileVsSafety","class $ { public static long launchShipId(Object e){return 0;} }")
stub(P+"radar.AirTargetCheck","""class $ { public static long surfaceId; public static boolean isAir(Level l,long id){return id!=surfaceId;}
    public static boolean isAir(Level l,long id,Object diagnostic){return isAir(l,id);}
    public static boolean isAirLiving(Level l,Object e){return false;} public static boolean airOnly(Object e){return true;} }""")
stub(P+"radar.SensorScanOps","class $ { public static boolean clear=true; public static boolean irClear(Level l,Vec3 a,Vec3 b){return clear;} }")
stub(CMP+"CampaignCombat","class $ { public static UUID owner(Object e){return null;} }")
stub(CMP+"CampaignRuntime","""class $ { public static boolean enabled(Level l){return false;}
    public static CampaignSavedData.Unit unit(Level l,long id){return null;} }""")
stub(CMP+"CampaignSavedData","""class $ {
    public static boolean contactId(long id){return false;} public static CampaignSavedData get(Level l){return null;}
    public Map<Long,Unit> units;
    public static class Unit {public boolean alive(){return true;} public boolean live(){return true;}
        public enum Kind { AIR; public int dx,dy,dz; public boolean mobile(){return true;} }
        public long contact; public Kind kind; public Vec3 pos,vel;}
}""")
stub(CMP+"CampaignIntel","""class $ { public static Vec3 sharedPos(Level l,Object u){return null;}
    public static Vec3 sharedVel(Level l,Object u){return null;} }""")
stub(CMP+"PlayerAirFeel","class $ { public static boolean aircraft(Object k){return true;} }")
stub(AAM+"IrHeatIndex","class $ { public static double heat=300000; public static double heatOfShip(Level l,long id){return heat;} }")
stub(AAM+"AamSeekerLogic","class $ { public static Vec3 sunDirection(Level l){return null;} }")
stub(AAM+"CountermeasureCloud","class $ { public static final int TYPE_FLARE=1; }")
stub(AAM+"DecoyCloudIndex","class $ { public static List<DecoySim> query(Level l,Vec3 p,double r,int t){return List.of();} }")
stub(AAM+"DecoySim","""class $ { public int age; public long launchShip; public long id(){return 0;}
    public Vec3 pos(){return Vec3.ZERO;} public Vec3 vel(){return Vec3.ZERO;} }""")


def method(source, signature):
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 1
    for pos in range(opening + 1, len(source)):
        if source[pos] == "{":
            depth += 1
        elif source[pos] == "}":
            depth -= 1
        if not depth:
            return source[start:pos+1]
    raise ValueError(signature)


def load_vs_adapter(src):
    # Use the production adapter against a fake world's VS loaded iterable.
    physics = (src/"vs2/VsPhysics.java").read_text(encoding="utf-8")
    loader = "public static List<Object> loadedShips(Level"
    if loader not in physics:
        return
    v = "com/yourname/radaraddon/vs2/VsPhysics.java"
    STUBS[v] = STUBS[v].replace(method(STUBS[v], loader), method(physics, loader))
    helper = (src/"vs2/VS2ReflectionHelper.java").read_text(encoding="utf-8")
    signatures = ["static List<Object> loadedShipSnapshot(", "private static Object loadedShipCollection(",
                  "private static void appendShips(Object", "private static Method classMethod("]
    h = "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java"
    STUBS[h] = STUBS[h][:STUBS[h].rindex("}")] + "\n".join(method(helper, sig) for sig in signatures) + "}"


def run_fixture(root, main_class="IrMovingSceneChecks", extra_sources=()):
    src = root / "src/main/java/com/yourname/radaraddon"
    load_vs_adapter(src)
    names = "IrRackSeeker IrScanBudget IrScanBudgetSlot IrSceneScan IrSceneShips IrSceneShipsSnap IrSignature IrHeatSource IrRackJudge IrRackView IrRackSeekerState IrSeekerLogic IrSeekerState IrSeekerSpec IrSeekerStep IrCue"
    if (src / "guidance/ir/IrProbeSample.java").exists():
        names += " IrProbeSample"
    files = [src / "guidance/ir" / (name+".java") for name in names.split()]
    diagnostic = src / "radar/AirTargetDiagnostic.java"
    if diagnostic.exists():
        files.append(diagnostic)
    files += [src / "guidance/aam" / (name+".java") for name in
              ("IrLaunchCueService", "IrCaptureKey", "IrCaptureSession", "IrObserveResult", "IrLaunchDecision")]
    files += [src/"vs2/VsShipCache.java", src/"guidance/aam/IrCaptureRules.java", src/"guidance/aam/IrCaptureDetail.java",
              LOCAL/"ir-tests"/(main_class+".java")]
    files += [src / path for path in extra_sources]
    with tempfile.TemporaryDirectory() as tmp:
        base = Path(tmp)
        for rel, body in STUBS.items():
            target = base / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(body, encoding="utf-8")
            files.append(target)
        subprocess.run(["java","-m","jdk.compiler/com.sun.tools.javac.Main","-encoding","UTF-8",
                        "-source","17","-target","17","-Xlint:-options","-d",str(base/"out"),*map(str,files)],check=True)
        return subprocess.run(["java","-cp",str(base/"out"),main_class]).returncode


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-root", type=Path, default=LOCAL.parents[1])
    raise SystemExit(run_fixture(parser.parse_args().source_root))
