"""Compile the production lease/roster/event coordinator against deterministic server and VS doubles."""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
BASE = ROOT / "src/main/java/com/yourname/radaraddon"
MOD = "com.yourname.radaraddon."
LEVEL = "net.minecraft.server.level."
IMPORTS = """
import java.util.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.arena.*;
import com.yourname.radaraddon.strike.*;
import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.vs2.*;
"""


def stubs(out):
    def write(name, body, imports=IMPORTS):
        pkg, cls = name.rsplit(".", 1)
        path = out / (name.replace(".", "/") + ".java")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(f"package {pkg};\n{imports}\npublic {body}\n", encoding="utf-8")

    write("net.minecraft.world.phys.Vec3", """record Vec3(double x,double y,double z) {
        public double distanceToSqr(Vec3 b) { return (x-b.x)*(x-b.x)+(y-b.y)*(y-b.y)+(z-b.z)*(z-b.z); }
    }""")
    write("net.minecraft.world.level.Level", """class Level { public static final Object OVERWORLD = new Object(); }""")
    write(LEVEL + "ServerPlayer", """class ServerPlayer {
        public Vec3 pos = new Vec3(0,0,0); public boolean alive=true,spectator;
        private final UUID uuid=UUID.randomUUID();
        public UUID getUUID(){return uuid;} public boolean isAlive(){return alive;} public boolean isSpectator(){return spectator;}
    }""")
    write("net.minecraftforge.common.util.FakePlayer", "class FakePlayer extends ServerPlayer {}")
    write(LEVEL + "FixtureServer", """class FixtureServer {
        public boolean thread=true;
        public List<Runnable> deferred=new ArrayList<>();
        public boolean isSameThread(){return thread;}
        public void execute(Runnable r){deferred.add(r);}
        public Map<UUID,ServerPlayer> registered=new HashMap<>();
        public FixtureServer getPlayerList(){return this;} public ServerPlayer getPlayer(UUID id){return registered.get(id);}
        public List<ServerLevel> worlds=new ArrayList<>(); public List<ServerLevel> getAllLevels(){return worlds;}
    }""")
    write(LEVEL + "ServerLevel", """class ServerLevel extends Level {
        public long now; public boolean live=true;
        public final Object dim; public final FixtureServer server;
        public final List<ServerPlayer> people=new ArrayList<>();
        public final Map<Long,VsPhysics.Hull> hulls=new HashMap<>();
        public final Map<Long,CampaignRuntime.Unit> units=new HashMap<>();
        public final Map<Long,com.yourname.radaraddon.ai.AiFeudPair> feuds=new HashMap<>();
        public final StrikeZoneSavedData strikes=new StrikeZoneSavedData();
        public final BomberRaidSavedData raids=new BomberRaidSavedData();
        public ServerLevel(FixtureServer server,Object dim){this.server=server;this.dim=dim;server.worlds.add(this);}
        public Object dimension(){return dim;} public List<ServerPlayer> players(){return people;}
        public long getGameTime(){return now;} public FixtureServer getServer(){return server;}
    }""")
    write("net.minecraftforge.eventbus.api.SubscribeEvent", "@interface SubscribeEvent {}")
    write("net.minecraftforge.fml.common.Mod", """@interface Mod {
        @interface EventBusSubscriber { String modid(); Bus bus(); enum Bus {FORGE} }
    }""")
    write("net.minecraftforge.event.TickEvent", """class TickEvent {
        public enum Phase {START,END}
        public static class LevelTickEvent { public Phase phase; public Level level;
            public LevelTickEvent(Level l,Phase p){level=l;phase=p;} }
    }""")
    write("net.minecraftforge.event.level.LevelEvent", """class LevelEvent {
        public static class Unload { Level l; public Unload(Level l){this.l=l;} public Level getLevel(){return l;} }
    }""")
    write("net.minecraftforge.event.server.ServerStoppingEvent", """class ServerStoppingEvent {
        FixtureServer s; public ServerStoppingEvent(FixtureServer s){this.s=s;} public FixtureServer getServer(){return s;}
    }""")
    write(MOD+"RadarAddonMod", 'class RadarAddonMod {public static final String MOD_ID="radaraddon";}')
    write(MOD+"ai.AiFarKeep", "class AiFarKeep {public static void forgetCombatState(ServerLevel l,long id){} }")
    write(MOD+"ai.AiFeudPair","class AiFeudPair {public Vec3 center;}")
    write(MOD+"ai.AiFeud","class AiFeud {public static AiFeudPair forShip(ServerLevel l,long id){return l.feuds.get(id);} }")
    write(MOD+"campaign.CampaignIntel", "class CampaignIntel { public static Vec3 playerPos(ServerPlayer p){return p.pos;} }")
    write(MOD+"campaign.CampaignRuntime","""class CampaignRuntime {
        public static class Unit {public long shipId; public boolean owned=true; public Vec3 center;}
        public static Unit unit(ServerLevel l,long id){return l.units.get(id);}
    }""")
    write(MOD+"campaign.CampaignBodies","""class CampaignBodies {
        public static boolean combatParticipant(ServerLevel l,long id){return l.units.get(id).owned;}
        public static Vec3 combatCenter(ServerLevel l,long id){return l.units.get(id).center;}
    }""")
    write(MOD+"vs2.VsPhysics","""class VsPhysics {
        public static class Hull {public long id; public Vec3 pos; public boolean playerStatic=true;
            public Hull(long id,double x){this.id=id;this.pos=new Vec3(x,0,0);} }
        public static java.util.function.LongConsumer pooled; public static java.util.function.Consumer<Object> deleting;
        public static void onShipDeleting(java.util.function.Consumer<Object> c){deleting=c;}
        public static void onShipPooled(java.util.function.LongConsumer c){pooled=c;}
        public static boolean isLiveLevel(ServerLevel l){return l.live;}
        public static long shipId(Object hull){return ((Hull)hull).id;}
        public static Object shipById(ServerLevel l,long id){return l.hulls.get(id);}
        public static boolean isShipInDimension(ServerLevel l,Object ship){return ship!=null && l.hulls.containsValue(ship);}
        public static Vec3 worldPos(Object ship){return ((Hull)ship).pos;}
    }""")
    write(MOD+"vs2.CombatHullTickets","""class CombatHullTickets {
        public static final Map<ServerLevel, Set<Long>> held=new HashMap<>();
        public static boolean ready=true;
        public static boolean retain(ServerLevel l,Object ship){
            if(!ready) return false;
            held.computeIfAbsent(l,k->new HashSet<>()).add(VsPhysics.shipId(ship)); return true;
        }
        public static void release(ServerLevel l,long id){Set<Long>s=held.get(l);if(s!=null)s.remove(id);}
        public static void clear(ServerLevel l){held.remove(l);}
    }""")
    write(MOD+"arena.ArenaState","enum ArenaState { CLOSED,COUNTDOWN,LIVE }")
    write(MOD+"arena.ArenaOps","class ArenaOps {public static ServerLevel level; public static ServerLevel resolveArenaLevel(FixtureServer s){return level;} }")
    write(MOD+"arena.ArenaConfig","class ArenaConfig {public static final double ARENA_ORIGIN_X=0,DEPLOY_Y=0,ARENA_ORIGIN_Z=0;}")
    write(MOD+"arena.ArenaParticipant","""class ArenaParticipant {
        public long shipEntityId; public boolean dead,fighter=true; public boolean isFighter(){return fighter;}
    }""")
    write(MOD+"arena.ArenaRoom","""class ArenaRoom { static final ArenaRoom room=new ArenaRoom();
        public ArenaState state=ArenaState.CLOSED; public final List<ArenaParticipant> seats=new ArrayList<>();
        public static ArenaRoom get(){return room;} public List<ArenaParticipant> all(){return seats;}
    }""")
    write(MOD+"bench.BenchRunner","""class BenchRunner {
        public static Object round; public static final Map<Long,Vec3> center=new HashMap<>();
        public static Vec3 combatCenter(ServerLevel l,long id){return center.get(id);}
        public static Object roundIdentity(){return round;}
    }""")
    write(MOD+"strike.StrikeZoneSavedData","""class StrikeZoneSavedData {
        public boolean enabled; public List<Zone> zones=new ArrayList<>();
        public static class Zone {public double x,y,z; public Set<Long> interceptIds=new HashSet<>();}
        public static StrikeZoneSavedData get(ServerLevel l){return l.strikes;}
    }""")
    write(MOD+"strike.BomberRaidSavedData","""class BomberRaidSavedData {
        public Raid raid; public static class Raid {public boolean live; public List<Plane> planes=new ArrayList<>();}
        public static class Plane {public long shipId; public boolean alive;}
        public static BomberRaidSavedData get(ServerLevel l){return l.raids;}
    }""")
    write(MOD+"ai.distant.LeaseTest", CASES, IMPORTS + """
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.common.util.FakePlayer;
import com.yourname.radaraddon.bench.BenchRunner;
""")


CASES = """
class LeaseTest {
    static int n;
    static void check(boolean b,String label){if(!b) throw new AssertionError(label);n++;}
    static void own(ServerLevel l,long id,double x) {
        VsPhysics.Hull h=new VsPhysics.Hull(id,x); l.hulls.put(id,h);
        CampaignRuntime.Unit u=new CampaignRuntime.Unit(); u.shipId=id;u.center=new Vec3(0,0,0);l.units.put(id,u);
    }
    static void tick(ServerLevel l){l.now+=4;CombatRetention.tick(new TickEvent.LevelTickEvent(l,TickEvent.Phase.START));}
    static boolean held(ServerLevel l,long id){return CombatHullTickets.held.getOrDefault(l,Set.of()).contains(id);}
    static boolean lease(ServerLevel l,long id){l.now++;return CombatRetention.refresh(l,id);}
    public static void main(String[] args){
        FixtureServer server=new FixtureServer(); ServerLevel l=new ServerLevel(server,Level.OVERWORLD);
        ServerLevel other=new ServerLevel(server,new Object()); long id=7;
        long wingId=73;own(l,wingId,10000);l.now=4;
        check(CombatRetention.refresh(l,wingId),"scheduling lease acquired");
        check(!CombatRetention.assessWing(l,wingId,false,4),"no slot from before admission");
        check(CombatRetention.assessWing(l,wingId,false,12),"late phase consumed");
        CombatRetention.release(l,wingId);l.now=20;
        check(CombatRetention.refresh(l,wingId),"scheduling lease reacquired");
        check(!CombatRetention.assessWing(l,wingId,false,20),"old lease schedule discarded");
        check(CombatRetention.assessWing(l,wingId,false,28),"reacquired slot progresses");
        CombatRetention.release(l,wingId); l.hulls.remove(wingId);l.units.remove(wingId);
        l.now=0;
        l.hulls.put(id,new VsPhysics.Hull(id,100));
        check(!lease(l,id) && !held(l,id),"wild ship is not enrolled");
        own(l,id,20000.1);check(!lease(l,id),"outside entry");
        l.hulls.get(id).pos=new Vec3(20000,0,0);check(lease(l,id) && held(l,id),"entry inclusive");
        check(!CombatRetention.active(other,id) && CombatRetention.cadenceBand(other,id)==0,"dimension guard");
        l.hulls.get(id).pos=new Vec3(20500,0,0);check(lease(l,id),"hysteresis inclusive");
        l.hulls.get(id).pos=new Vec3(20500.1,0,0);check(!lease(l,id) && !held(l,id),"exit");
        own(l,id,1);check(lease(l,id),"reentry");check(CombatRetention.cadenceBand(l,id)==0,"near");
        l.hulls.get(id).pos=new Vec3(2000,0,0);check(lease(l,id) && CombatRetention.cadenceBand(l,id)==1,"mid");
        l.hulls.get(id).pos=new Vec3(8000,0,0);check(lease(l,id) && CombatRetention.cadenceBand(l,id)==2,"far");
        CombatHullTickets.ready=false;check(!lease(l,id) && !held(l,id) && !CombatRetention.active(l,id),"ticket refusal releases");
        CombatHullTickets.ready=true;check(lease(l,id),"normal recovery");l.units.get(id).owned=false;
        check(!lease(l,id) && !held(l,id),"owner withdrew");
        own(l,id,1);check(lease(l,id),"new unit");
        VsPhysics.pooled.accept(id);
        check(!CombatRetention.active(l,id) && !held(l,id) && !lease(l,id),"old owner cannot rebind reused id");
        VsPhysics.Hull reused=l.hulls.remove(id);
        check(!lease(l,id),"missing ship data during recycle");
        l.hulls.put(id,reused);check(!lease(l,id),"same stale owner after hull reappears");
        own(l,id,15);check(lease(l,id),"new owner with same numeric id");
        VsPhysics.deleting.accept(l.hulls.get(id));check(!lease(l,id) && !held(l,id),"delete revokes old owner");
        l.units.remove(id);check(!lease(l,id),"retired");
        l.hulls.clear();l.units.clear();

        for(int i=1;i<=32;i++) {own(l,i,100+i);check(lease(l,i),"admitted "+i);}
        check(CombatHullTickets.held.get(l).size()==32,"capacity includes all eight normal stress participants");
        own(l,33,100);check(!lease(l,33) && !held(l,33),"bounded 33rd");
        VsPhysics.pooled.accept(1);
        check(lease(l,33),"revoked owner no longer consumes active ticket capacity");
        check(!lease(l,1),"stale pool owner stays denied after replacement");
        CombatRetention.unload(new LevelEvent.Unload(l));check(!held(l,33) && !CombatRetention.active(l,33),"unload");
        l.units.clear();l.hulls.clear();

        own(l,id,10);check(lease(l,id),"source dimension");own(other,id,10);check(lease(other,id),"new dimension");
        check(!held(l,id) && held(other,id) && !CombatRetention.active(l,id),"migration releases issuing dimension");
        CombatRetention.release(l,id);check(held(other,id),"old-dimension callback cannot release arrival");
        CombatRetention.release(other,id);check(!held(other,id),"explicit release");
        l.units.clear();l.hulls.clear();

        ArenaOps.level=l;ArenaRoom.get().state=ArenaState.LIVE;
        for(int i=1;i<=8;i++){
            ArenaParticipant p=new ArenaParticipant();p.shipEntityId=i;ArenaRoom.get().seats.add(p);
            l.hulls.put((long)i,new VsPhysics.Hull(i,i*1000));
        }
        l.now=0;tick(l);
        for(int i=1;i<=8;i++)check(held(l,i) && l.hulls.get((long)i).playerStatic,"player arena retains hull without unfreezing");
        ArenaRoom.get().seats.get(2).dead=true;tick(l);check(!held(l,3),"loss removes arena lease");
        ArenaRoom.get().state=ArenaState.CLOSED;tick(l);check(CombatHullTickets.held.get(l).isEmpty(),"round completion");

        l.feuds.put(id,new com.yourname.radaraddon.ai.AiFeudPair());l.hulls.get(id).pos=new Vec3(19999,0,0);
        l.feuds.get(id).center = new Vec3(0,0,0);
        check(lease(l,id),"fixed feud midpoint anchors without players");
        l.feuds.get(id).center = null;
        FakePlayer fake=new FakePlayer();l.people.add(fake);server.registered.put(fake.getUUID(),fake);
        check(!lease(l,id),"fake pilot cannot anchor");
        ServerPlayer real=new ServerPlayer();l.people.add(real);
        check(!lease(l,id),"unregistered player cannot anchor");
        server.registered.put(real.getUUID(),real);real.spectator=true;check(!lease(l,id),"spectator cannot anchor");
        real.spectator=false;check(lease(l,id),"live player anchors feud");
        server.thread=false;VsPhysics.pooled.accept(id);server.thread=true;
        l.feuds.put(id,new com.yourname.radaraddon.ai.AiFeudPair());check(lease(l,id),"new feud object before async release");
        for(Runnable r:server.deferred) r.run();
        check(held(l,id) && CombatRetention.active(l,id),"deferred old release cannot cancel new owner");
        l.feuds.clear();tick(l);l.now++;check(!lease(l,id),"feud expired");
        BenchRunner.round=new Object();BenchRunner.center.put(id,new Vec3(0,0,0));
        check(lease(l,id),"bench case via explicit round membership");
        VsPhysics.pooled.accept(id);check(!lease(l,id),"same expired bench round");
        BenchRunner.round=new Object();check(lease(l,id),"new bench round");
        BenchRunner.center.clear();check(!lease(l,id),"bench cleanup");

        l.strikes.enabled=true;StrikeZoneSavedData.Zone zone=new StrikeZoneSavedData.Zone();
        zone.interceptIds.add(id);l.strikes.zones.add(zone);
        check(lease(l,id),"explicit interceptor group");
        zone.interceptIds.clear();check(!lease(l,id),"removed interceptor");
        BomberRaidSavedData.Raid raid=new BomberRaidSavedData.Raid();raid.live=true;l.raids.raid=raid;
        BomberRaidSavedData.Plane plane=new BomberRaidSavedData.Plane();plane.alive=true;plane.shipId=id;
        raid.planes.add(plane);check(lease(l,id),"explicit raid plane");
        plane.alive=false;check(!lease(l,id),"raid death");plane.alive=true;
        check(lease(l,id),"restart");l.strikes.enabled=false;check(!lease(l,id),"disabled strikes");
        own(l,id,10);check(lease(l,id),"active before stopping");
        CombatRetention.stop(new ServerStoppingEvent(server));
        check(!held(l,id) && !CombatRetention.active(l,id),"server stop");
        System.out.println(n+" coordinator assertions passed");
    }
}"""


def main():
    sources = [BASE / f"ai/distant/{name}.java" for name in ("CombatRetention", "CombatRoster", "CombatLease", "CombatCadence")]
    with tempfile.TemporaryDirectory() as temp:
        out = Path(temp)
        stubs(out)
        compiler = [shutil.which("javac")] if shutil.which("javac") else ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main"]
        subprocess.run([*compiler, "-source", "17", "-target", "17", "-Xlint:-options", "-encoding", "UTF-8",
                        "-d", temp, *map(str,sources), *map(str, out.rglob("*.java"))], check=True)
        subprocess.run(["java", "-cp", temp, MOD+"ai.distant.LeaseTest"], check=True)


if __name__ == "__main__":
    main()
