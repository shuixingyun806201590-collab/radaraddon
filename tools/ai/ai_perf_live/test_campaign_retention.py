"""Run the production campaign selection methods with in-memory Forge/VS type doubles on Java 17+."""
from pathlib import Path
import shutil
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[3]
CAMPAIGN = ROOT / "src/main/java/com/yourname/radaraddon/campaign"
BODIES = (CAMPAIGN / "CampaignBodies.java").read_text()


def method(source, declaration):
    start = source.index(declaration)
    opening = source.index("{", start)
    depth = 1
    for end in range(opening + 1, len(source)):
        if source[end] == "{":
            depth += 1
        elif source[end] == "}":
            depth -= 1
            if depth == 0:
                return source[start:end + 1]
    raise ValueError(declaration)


METHODS = [
    "public static boolean combatParticipant(",
    "static boolean combatDuty(",
    "public static Vec3 combatCenter(",
    "private static Vec3 combatCenter(",
    "static boolean combatSpawn(",
]
STUBS = """
import java.util.*;

class CampaignTest {
    static final int QUIET_TICKS = 200;
    record Vec3(double x, double y, double z) {
        double distanceToSqr(Vec3 b){ return Math.pow(x-b.x,2)+Math.pow(y-b.y,2)+Math.pow(z-b.z,2); }
    }
    static final Vec3 ORIGIN = new Vec3(0,0,0);
    enum CampaignKind { FIGHTER, T72; boolean mobile() { return this == FIGHTER; } }
    static class CampaignUnit {
        long shipId=4, trackSeen=-100000, lastHit=-1000; int battleNode=1; boolean alive=true, live=true, pausedHeld;
        String task="PATROL"; CampaignKind kind=CampaignKind.FIGHTER; Vec3 pos=ORIGIN, lastKnown=ORIGIN;
        boolean alive(){return alive;} boolean live(){return live;}
    }
    static class CampaignNode {long battleStart=-1; Vec3 pos=ORIGIN;}
    static class CampaignSavedData {
        long clock=1000; boolean enabled=true, paused; Map<Integer,CampaignNode> nodes=new HashMap<>();
        static CampaignSavedData get(ServerLevel l){return l.data;}
    }
    static class CampaignRuntime {
        static CampaignUnit unit(ServerLevel l,long id){return l.unit;}
        static boolean committed(CampaignUnit u){return Set.of("ENGAGE","INVESTIGATE","REINFORCE","RAID").contains(u.task);}
    }
    static class ServerShip {boolean ours=true;}
    static class ServerLevel {
        CampaignUnit unit=new CampaignUnit(); CampaignSavedData data=new CampaignSavedData();
        ServerShip ship=new ServerShip(); boolean elsewhere;
        List<ServerPlayer> players=new ArrayList<>(); List<ServerPlayer> players(){return players;}
    }
    static class ServerPlayer {boolean spectator; boolean isAlive(){return true;} boolean isSpectator(){return spectator;}}
    static class FakePlayer extends ServerPlayer {}
    static class CampaignIntel {static Vec3 playerPos(ServerPlayer p){return ORIGIN;}}
    static class VsPhysics {
        static Object shipById(ServerLevel l,long id){return l.ship;}
        static boolean knownElsewhere(ServerLevel l,Object hull){return l.elsewhere;}
    }
    static class CampaignGroundTanks {static boolean combatParticipant(CampaignSavedData d,CampaignUnit u){return false;}}
    static class CombatRetention {
        static double ENTER_RANGE=20000; static boolean capacity=true;
        static boolean hasCapacity(ServerLevel l){return capacity;}
        static double distanceSquared(ServerLevel l,Vec3 at,Vec3 center){
            double distance=center==null?Double.POSITIVE_INFINITY:at.distanceToSqr(center);
            for(ServerPlayer p:l.players()) if (p.isAlive()&&!p.isSpectator()&&!(p instanceof FakePlayer))
                distance=Math.min(distance,at.distanceToSqr(CampaignIntel.playerPos(p)));
            return distance;
        }
    }
    static boolean matches(ServerShip hull, CampaignUnit u){return hull.ours;}
"""
TEST = """
    static int checks;
    static void check(boolean pass,String why){if (!pass) throw new AssertionError(why); checks++;}
    public static void main(String[] args){
        ServerLevel l=new ServerLevel(); CampaignUnit u=l.unit; CampaignSavedData d=l.data;
        CampaignNode node=new CampaignNode(); node.pos=new Vec3(50000,0,0); d.nodes.put(1,node);
        check(!combatParticipant(l,4), "quiet patrol");
        u.task="ENGAGE";
        check(combatParticipant(l,4), "engaged hull");
        check(!combatParticipant(l,999), "contact alias cannot claim another hull");
        u.live=false; check(!combatParticipant(l,4), "virtual id"); u.live=true;
        u.alive=false; check(!combatParticipant(l,4), "dead hull"); u.alive=true;
        l.ship.ours=false; check(!combatParticipant(l,4), "pool reuse"); l.ship.ours=true;
        l.elsewhere=true; check(!combatParticipant(l,4), "cross-dimension"); l.elsewhere=false;
        u.pausedHeld=true; check(!combatParticipant(l,4), "held"); u.pausedHeld=false;
        d.paused=true; check(!combatParticipant(l,4), "paused"); d.paused=false;
        d.enabled=false; check(!combatParticipant(l,4), "campaign disabled"); d.enabled=true;
        for(String task:List.of("ENGAGE","INVESTIGATE","RAID","RETAKE","SUPPLY","REINFORCE")){
            u.task=task; check(combatDuty(d,u),task);
        }
        u.task="PATROL"; node.battleStart=700;
        check(!combatDuty(d,u), "other patrol at active node");
        u.trackSeen=800; check(combatDuty(d,u), "lost track inside ongoing battle");
        check(combatCenter(l,4)==node.pos, "assigned battle node");
        node.battleStart=-1;
        check(!combatDuty(d,u), "ended battle");
        check(combatCenter(l,4)==null, "no self anchor");
        u.lastHit=d.clock-199; check(combatDuty(d,u), "recent damage");
        u.lastHit=d.clock-200; check(!combatDuty(d,u), "damage window elapsed");
        u.task="REINFORCE"; u.pos=new Vec3(20000,0,0);
        l.players.add(new FakePlayer()); check(!combatSpawn(l,d,u), "fake pilot may not anchor");
        ServerPlayer player=new ServerPlayer(); l.players.add(player); player.spectator=true;
        check(!combatSpawn(l,d,u), "spectator may not anchor"); player.spectator=false;
        check(combatSpawn(l,d,u), "20km from player");
        u.pos=new Vec3(20001,0,0); check(!combatSpawn(l,d,u), "outside entry");
        node.battleStart=700; u.pos=new Vec3(70000,0,0);
        check(combatSpawn(l,d,u), "20km from assigned battle center, far from player");
        u.pos=new Vec3(70001,0,0); check(!combatSpawn(l,d,u), "outside both centers");
        u.task="RAID"; u.lastKnown=u.pos; check(combatSpawn(l,d,u), "assigned raid objective");
        CombatRetention.capacity=false; check(!combatSpawn(l,d,u), "global slots full");
        System.out.println("campaign selection "+checks+" passed");
    }
}
"""


def run():
    # These source checks cover the call sites outside the Java fixture, including slot-pressure eviction.
    assert "CombatRetention.refresh(l, u.shipId)" in method(BODIES, "private static boolean virtualize(")
    assert "CombatRetention.release(l, u.shipId)" in method(BODIES, "private static void revert(")
    assert "CombatRetention.refresh(l,u.shipId)" in method(BODIES, "private static boolean bind(")
    shell = (CAMPAIGN / "CampaignShell.java").read_text()
    assert "CombatRetention.active(l, u.shipId)" in method(shell, "static void tick(")
    ground = (CAMPAIGN / "CampaignGroundTanks.java").read_text()
    assert "CombatRetention.refresh(l, u.shipId)" in method(ground, "private static boolean virtualizePlatoon(")
    code = "\n".join(method(BODIES, d) for d in METHODS)
    code = code.replace("org.valkyrienskies.core.api.ships.ServerShip", "ServerShip")
    code = code.replace("net.minecraftforge.common.util.FakePlayer", "FakePlayer")
    with tempfile.TemporaryDirectory() as scratch:
        path = Path(scratch, "CampaignTest.java")
        path.write_text(STUBS + code + TEST)
        compiler = [shutil.which("javac")] if shutil.which("javac") else ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main"]
        subprocess.run([*compiler, "-encoding", "UTF-8", str(path)], check=True)
        subprocess.run(["java", "-cp", scratch, "CampaignTest"], check=True)


if __name__ == "__main__":
    run()
