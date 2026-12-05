"""Exercise the production HSE transit decision with stubbed resident/cold world columns."""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
BASE = ROOT / "src/main/java/com/yourname/radaraddon"


def method(text, signature):
    start = text.index(signature)
    first = text.index("{", start)
    depth = 1
    for i in range(first + 1, len(text)):
        if text[i] == "{":
            depth += 1
        if text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[start:i + 1]
    raise ValueError(signature)


STUB = """
class FlightTest {
    static class Vec3 {
        double x,y,z;
        Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
        double lengthSqr(){return x*x+y*y+z*z;}
        double length(){return Math.sqrt(lengthSqr());}
    }
    static class Data {
        String marked;
        boolean contains(String name){return marked!=null;}
        boolean getBoolean(String name){return false;}
        String getString(String name){return marked==null?"":marked;}
        void putString(String name,String value){marked=value;}
    }
    static class Entity {
        ServerLevel world; Data data=new Data(); long launcher;
        boolean tagged=true, admitted=true, originalTicketless; int tickCount;
        java.util.UUID getUUID(){return new java.util.UUID(0,1);}
        double getX(){return pos.x;} double getY(){return pos.y;} double getZ(){return pos.z;}
        Vec3 pos=new Vec3(8,200,8), delta=new Vec3(0,0,0);
        ServerLevel level(){return world;} Data getPersistentData(){return data;}
        Vec3 position(){return pos;} Vec3 getDeltaMovement(){return delta;}
        double getBbHeight(){return 1;} double getBbWidth(){return 1;}
    }
    static class ServerLevel {
        String key="minecraft:overworld";
        ServerLevel dimension(){return this;} String location(){return key;}
        boolean existing,entities,lease,neverGenerated; int coldX=Integer.MIN_VALUE;
        ServerLevel getChunkSource(){return this;}
        Object getChunkNow(int x,int z){return existing && x!=coldX?this:null;}
        boolean areEntitiesLoaded(long pos){return entities;}
        int getMaxBuildHeight(){return 320;}
    }
    static class WeaponFlightTrack {int dimKey, missing; Object ticket; boolean held;}
    static final java.util.Map<java.util.UUID,WeaponFlightTrack> TRACKS=new java.util.HashMap<>();
    static int holds,drops;
    static void forget(ServerLevel level,java.util.UUID id){TRACKS.remove(id);}
    static boolean isChunkloadWeapon(Entity e){return true;}
    static void dropTicket(ServerLevel l,WeaponFlightTrack t){t.ticket=null;drops++;}
    static void holdAt(ServerLevel l,WeaponFlightTrack t,Entity e,double x,double y,double z,double vx,double vz){holds++;}
    static class ChunkFreeWeapons {
        static boolean skipTickets(Entity e){return e.originalTicketless;}
        static boolean combatFlightWithoutTicket(ServerLevel l,Entity e){return FlightTest.combatFlightWithoutTicket(l,e);}
    }
    static class TerrainCache {}
    static int terrainState=2;
    static int coverage(ServerLevel l,TerrainCache c,int x,int z,double lowY,long now,boolean flight){return terrainState;}
    record AmmoHeightSample(int maxHeight) {}
    static class AmmoBaseHeightService {
        static AmmoHeightSample sample; static int offers;
        static AmmoHeightSample lookupChunkFree(ServerLevel l,int x,int z){return sample;}
        static void offer(ServerLevel l,int x,int z){offers++;}
    }
    static class CombatRetention {static boolean active(ServerLevel l,long id){return l.lease && id==11;}}
    static class BreadMissileVsSafety {static long launchShipId(Entity e){return e.launcher;}}
    static class VS2ShipOps { static boolean looksLikeShipyardCoord(Vec3 pos){return Math.abs(pos.x)>8e6;}}
    static class Mth {static int floor(double value){return (int)Math.floor(value);}}
    static class ChunkPos {static long asLong(int x,int z){return (long)x<<32 | (0xffffffffL&z);}}
    static class ChunkDemand {static boolean ungeneratedForFlight(ServerLevel l,int x,int z){return l.neverGenerated;}}
    static boolean supportsLogicalFlight(Entity e){return e!=null && e.tagged;}
    static boolean active(Entity e){return e.admitted;}
"""
TEST = """
    static int checks;
    static void check(boolean pass,String why){if(!pass)throw new AssertionError(why);checks++;}
    public static void main(String[] args){
        ServerLevel l=new ServerLevel(); Entity e=new Entity(); e.world=l;
        check(!combatRound(l,e), "no launcher");
        e.launcher=11;check(!combatRound(l,e),"unregistered hull");
        l.lease=true;e.tickCount=4;check(!combatRound(l,e),"late identity cannot claim shot");
        e.tickCount=0;e.tagged=false;check(!combatRound(l,e),"external type");
        e.tagged=true;check(combatRound(l,e),"explicit active launcher");
        l.lease=false;e.tickCount=99;check(combatRound(l,e),"shot identity survives representation changes");
        check(!combatRound(new ServerLevel(),e),"wrong level object");
        ServerLevel nether=new ServerLevel();nether.key="minecraft:the_nether";e.world=nether;
        check(!combatRound(nether,e),"transfer rejects old authorization on destination entity");
        e.world=l;check(!combatRound(l,e),"return trip cannot revive authorization");
        e.data=new Data();e.tickCount=0;l.lease=true;check(combatRound(l,e),"fresh launch after transfer fixture");
        e.admitted=false;check(!combatFlightWithoutTicket(l,e),"prevents unsafe drop before HSE admission");
        e.admitted=true;l.existing=true;l.entities=true;
        check(combatFlightWithoutTicket(l,e),"resident corridor");
        l.entities=false;check(!combatFlightWithoutTicket(l,e),"resident blocks, pending entities");
        l.existing=false;l.neverGenerated=true;
        check(!combatFlightWithoutTicket(l,e),"low altitude without ground evidence");
        e.pos.y=500;e.delta=new Vec3(10,0,0);
        check(combatFlightWithoutTicket(l,e),"fresh high air corridor");
        l.neverGenerated=false;check(!combatFlightWithoutTicket(l,e),"saved cold column even above-build");
        l.existing=true;l.entities=true;l.coldX=0;
        check(!combatFlightWithoutTicket(l,e),"one missing column in swept corridor");
        l.coldX=Integer.MIN_VALUE;e.delta=new Vec3(140,0,0);
        check(!combatFlightWithoutTicket(l,e),"bounded work on extreme motion");
        e.delta=new Vec3(0,0,0);e.pos.x=20e6;check(!combatFlightWithoutTicket(l,e),"shipyard frame");
        e.pos.x=Double.NaN;check(!combatFlightWithoutTicket(l,e),"invalid motion");
        // Execute the real pulse dispatch, including first-pulse and replayed in-flight states.
        e.pos=new Vec3(8,100,8);e.delta=new Vec3(100,0,0);e.originalTicketless=true;
        l.entities=false;l.existing=false;l.neverGenerated=false;
        pulse(l,e);check(holds==0 && drops==1,"existing ticketless low/cold/fast combat never adds");
        e.data=new Data();e.tickCount=100;e.launcher=0;
        pulse(l,e);check(holds==0 && drops==2,"unrelated original ticketless retained");
        e.tickCount=0;e.launcher=11;check(combatRound(l,e),"fresh issuer");
        e.originalTicketless=false;l.existing=true;l.entities=true;e.delta=new Vec3(0,0,0);
        pulse(l,e);check(holds==0,"safe combat corridor suppresses original ticket");
        l.existing=false;pulse(l,e);check(holds==1,"uncertain original ticketed corridor preserves baseline");
        e.data=new Data();e.launcher=0;l.existing=true;pulse(l,e);check(holds==2,"unrelated original ticket remains");
        TerrainCache cache=new TerrainCache();l.neverGenerated=true;
        check(flightCoverage(l,cache,0,0,320,0,true,true,true)==0,"above-build is exact world air");
        check(flightCoverage(l,cache,0,0,319,0,true,true,true)==2,"missing surface below-build waits");
        check(AmmoBaseHeightService.offers==1,"height metadata requested");
        AmmoBaseHeightService.sample=new AmmoHeightSample(120);
        check(flightCoverage(l,cache,0,0,140,0,true,true,true)==5,"sampled corridor");
        check(flightCoverage(l,cache,0,0,100,0,true,true,true)==6,"surface contact");
        l.neverGenerated=false;check(flightCoverage(l,cache,0,0,140,0,true,true,true)==2,"cold saved data needs precise read");
        System.out.println("combat projectile transit "+checks+" passed");
    }
}
"""


def run():
    world = (BASE / "world/ChunkFreeWeapons.java").read_text()
    code = method(world, "public static boolean combatRound(") + method(world, "public static boolean combatFlightWithoutTicket(")
    terrain = (BASE / "munition/terrain/AmmoTerrainProvider.java").read_text()
    native_source = (BASE / "WeaponFlightChunkSupport.java").read_text()
    native = method(native_source, "public static void pulse(")
    code += method(terrain, "private static int flightCoverage(") + native
    for prefix in ["com.yourname.radaraddon.world.", "com.yourname.radaraddon.ai.distant.", "com.yourname.radaraddon.vs2.",
                   "com.yourname.radaraddon.", "net.minecraft.util.", "net.minecraft.world.level."]:
        code = code.replace(prefix, "")
    with tempfile.TemporaryDirectory() as scratch:
        path = Path(scratch, "FlightTest.java")
        path.write_text(STUB + code + TEST)
        compiler = [shutil.which("javac")] if shutil.which("javac") else ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main"]
        subprocess.run([*compiler, "-encoding", "UTF-8", str(path)], check=True)
        subprocess.run(["java", "-cp", scratch, "FlightTest"], check=True)
    # Verify which production paths the decision actually controls, independently of the Java fixture.
    assert native.index("skipTickets") < native.index("combatFlightWithoutTicket") < native.index("holdAt(")
    join = method(native_source, "public static void onJoin(")
    assert "pulse(sl, e)" in join and "holdAt(" not in join
    assert "combatRound(sl, e)" in method(world, "public static void join(")
    assert "t.held && t.ticket != null" in method(native_source, "public static void tickLevel(")
    runtime = (BASE / "munition/runtime/MunitionRuntime.java").read_text()
    collide = method(runtime, "private boolean collide(")
    prep = collide[collide.index("if (combatFlight)"):collide.index("} else {", collide.index("if (combatFlight)"))]
    assert "AmmoBaseHeightService.prefetch" in prep and "AmmoChunkLeases.request" not in prep
    for hook in ["AmmoTerrainProvider.queryChunkFree", "CampaignCollision.trace", "requestImpact(r,hit)",
                 "candidate.getBoundingBox()", "LeasePurpose.COLLISION"]:
        assert hook in collide, hook
    assert "combatFlight && lowY >= level.getMaxBuildHeight()" in terrain
    assert "WorldShipRayClip.clipMunition" in terrain and "WorldShipRayClip.clipFluid" in terrain
    assert "LeasePurpose.EVENT" in method(runtime, "private void commitImpact(")


if __name__ == "__main__":
    run()
