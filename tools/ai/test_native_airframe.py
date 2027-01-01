"""Exercise actual uncrewed damage routing and flight ticks against in-memory ship, world and effect adapters."""
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parents[2] / 'src/main/java/com/yourname/radaraddon'
CRAFT = ROOT / 'testflight/craft'


def section(name, start, stop):
    src = (CRAFT / (name + '.java')).read_text('utf8')
    left = src.index(start)
    return src[left:src.index(stop, left)]


JAVA = """
package com.yourname.radaraddon.testflight.craft;
import com.yourname.radaraddon.cannon.*;
import com.yourname.radaraddon.radionet.*;
import com.yourname.radaraddon.campaign.CampaignKind;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

class MinecraftServer {
    final ServerLevel level=new ServerLevel(), other=new ServerLevel();
    List<ServerLevel> getAllLevels(){return List.of(level,other);}
    MinecraftServer getPlayerList(){return this;}
    ServerPlayer getPlayer(UUID id){throw new AssertionError();}
}
class ServerLevel {
    long now; int landings, flames, kills, disabled, sunk;
    List<Integer> fx=new ArrayList<>();
    MinecraftServer getServer(){throw new AssertionError();}
    long getGameTime(){return now;}
    void sendParticles(Object... args){flames++;}
}
class ServerPlayer { UUID getUUID(){return null;} boolean isAlliedTo(ServerPlayer p){return false;} }
class CraftLease {
    long shipId, damageSource; boolean flightSeat; ServerLevel origin; UUID player,damageOwner;
    AirframeHealth health; DistressWindow distress;
}
class CraftSessions {
    static Map<Long,CraftLease> ACTIVE=Map.of(),GRACE=Map.of(),DEPARTING=Map.of();
    static void creditLoss(CraftLease s){throw new AssertionError();}
    @routing@
    @damage@
}
class Vec3 {double x,y,z; double distanceToSqr(Vec3 v){return 0;}}
class VsPhysics {
    static java.util.function.LongConsumer returned;
    static void onShipPooled(java.util.function.LongConsumer f){returned=f;}
    static Object loadedShipById(ServerLevel l,long id){
        assert l==Check.server.level : "wrong dimension";
        return id==7 ? Check.ship : null;
    }
    static double inertiaMassOrNaN(Object hull){return Check.mass;}
    static Vec3 worldPos(Object hull){return new Vec3();}
    static Vec3 linearVelocity(Object hull){return new Vec3();}
    static Check worldBounds(Object hull){return Check.ship;}
}
class TaovPilotAuthority {
    static TaovPilotAuthority lease;
    TaovPilotOwner owner=TaovPilotOwner.SHIP; long shipId=7;
    static TaovPilotAuthority holder(String key,long id){return lease;}
    static List<TaovPilotAuthority> leases(String key){return List.of();}
}
enum TaovPilotOwner {SHIP}
class TaovAirFlightBridge {
    static String worldKey(ServerLevel l){return "";}
    static void disableFlight(ServerLevel l,Object hull){assert hull==Check.ship; l.disabled++;}
}
class IffRegistry {static boolean isFriend(Object... args){return false;}}
class Snap {
    final boolean hasBb=true; final String type; final boolean flightController;
    Snap(String t,boolean controller){type=t; flightController=controller;}
}
class TaovAllyIff {
    static boolean isSameTeamOrAlly(Object... args){return false;}
    static boolean ensure(){return true;}
    static void begin(ServerLevel l){}
    static Snap aiSnap(ServerLevel l,long id){
        boolean fixed=AirdropCatalog.BLUEPRINT.equals(Check.name);
        return new Snap(Check.air&&!fixed?"helicopter":"ship",Check.air&&fixed);
    }
    @iff@
}
class AiInfoName {static String of(Object hull){assert hull==Check.ship; return Check.name;}}
class TaovAiBridge {static boolean pooled(long id){return Check.pool;}}
class TacRoster {
    static Set<Long> active(){return Set.of();}
    static boolean flies(long id){return false;}
    static void stop(ServerLevel l,long id){throw new AssertionError();}
}
class GaRoster extends TacRoster {} class HeliRoster extends TacRoster {}
class GaDriver extends TacRoster {} class HeliDriver extends TacRoster {} class TacDriver extends TacRoster {}
class DsAirPilotClaim {
    static boolean driven(long id,long now){return false;}
    static void collect(long t,Set<Long> ids){}
    static void retire(long id){}
}
class CampaignSiege { @transport@ }
class CampaignUnit {long shipId=7; String task="SUPPLY"; double hp; CampaignKind kind=CampaignKind.HELI;}
class CampaignRuntime {static CampaignUnit unit(ServerLevel l,long id){return null;}}
class CampaignEvents {static void cannon(Object... args){throw new AssertionError();}}
class CampaignAiPilots {static void release(Object... args){}}
class AircraftLanding {
    static boolean campaignAircraft(CampaignUnit u){return u.kind==CampaignKind.HELI;}
    boolean tickFlight(ServerLevel l,Object hull,long id){l.landings++; return false;}
}
class HitMarkerServer {
    static boolean friendlyHull(Object... args){return false;}
    static void vehicle(ServerLevel l,UUID o,long src,long id,boolean kill){assert kill; l.kills++;}
}
class AiCombatMass {
    static void sinkExact(ServerLevel l,long id,double kg){assert id==7 && kg==Check.mass; l.sunk++;}
}
enum ShipDamageKind {MASS_FRACTION}
enum ParticleTypes {FLAME}
class FlightEffect {
    @smoke@
    static void send(ServerLevel l,int k,Vec3 a,Vec3 b){l.fx.add(k);}
}
class CrashFlight {
    static double surface(ServerLevel l,Vec3 p){return 0;}
    static void slow(Object hull,Vec3 v,double kg){}
}
@airframes@
class Check {
    static MinecraftServer server;
    static final Check ship=new Check();
    static boolean pool,air=true;
    static String name;
    static double mass;
    double minY=500;
    static void fire(){
        var gun=AircraftCannonProfile.TWIN;
        CraftSessions.cannonDamage(server.level,7,1,null,gun.id,gun.airframeDamage(CannonAmmo.HEI));
    }
    static void advance(int ticks){
        for(int i=0;i<ticks;i++){
            server.level.now++;
            AiAirframes.tick(server);
        }
    }
    static void run(String role,String blueprint,int max){
        server=new MinecraftServer(); var l=server.level;
        name=blueprint; ship.minY=500; mass=100000;
        air=false; assert !CraftSessions.tracksDamage(l,7);
        air=true; pool=true; assert !CraftSessions.tracksDamage(l,7);
        pool=false; TaovPilotAuthority.lease=new TaovPilotAuthority();
        assert !CraftSessions.tracksDamage(l,7);
        TaovPilotAuthority.lease=null;
        assert CraftSessions.tracksDamage(l,7) : blueprint+" ignored without a lease";
        assert !CraftSessions.tracksDamage(l,8);
        advance(2); assert l.landings==0;
        var hp=AirframeHealth.board(7,mass);
        int hits=0,light=0,heavy=0;
        while(!hp.destroyed() && hits<max){
            double old=hp.hp();
            fire(); hits++;
            assert hp.hp()<old;
            assert Math.abs(hp.hp()-Math.max(0,1-hits*(max==26?.039:.078)))<1e-8;
            l.fx.clear(); l.flames=0;
            int before=l.landings;
            advance(9);
            if(hp.destroyed())break;
            assert l.landings==before+9 : "lost contact between hits";
            assert l.fx.contains(FlightEffect.LIGHT_SMOKE)==(hp.hp()<=.70 && hp.hp()>.40);
            assert l.fx.contains(FlightEffect.SMOKE)==(hp.hp()<=.40);
            assert (l.flames>0)==(hp.hp()<=.40);
            if(light==0 && l.fx.contains(FlightEffect.LIGHT_SMOKE))light=hits;
            if(heavy==0 && l.fx.contains(FlightEffect.SMOKE))heavy=hits;
        }
        assert hits==max && hp.destroyed() : "unexpected hit count "+hits+" ("+hp.hp()+")";
        assert AiAirframes.down(7) && !CraftSessions.tracksDamage(l,7);
        assert l.fx.contains(FlightEffect.FALL);
        fire(); AiAirframes.destroy(l,7,ship,null);
        assert l.disabled==1 && l.sunk==1 && l.kills==1;
        ship.minY=0; advance(3);
        assert Collections.frequency(l.fx,FlightEffect.IMPACT)==1;
        VsPhysics.returned.accept(7); AirframeHealth.forget(7);
        assert !AiAirframes.down(7);
        System.out.println("PASS "+role+" hits="+hits+", light/heavy="+light+"/"+heavy+", fall, contact, single shutdown and sink");
    }
    public static void main(String[] args){
        String rotor=AirSupportCatalog.model(AirSupportCatalog.SHUTTLE);
        run("airdrop",AirdropCatalog.BLUEPRINT,26);
        run("rotor",rotor,26);
        run("rotor-alt","default:"+rotor+"-2",26);
        run("shuttle",AirSupportCatalog.BLUEPRINTS.get(AirSupportCatalog.SHUTTLE),26);
        run("standard","fighter",13);
        name=AirdropCatalog.BLUEPRINT; ship.minY=500;
        var hp=AirframeHealth.board(7,mass);
        fire(); advance(4); mass*=.82; advance(1);
        assert Math.abs(hp.hp()-.60)<1e-8 : "mass sample missing after quiet ticks";
        int checks=server.level.landings;
        air=false; advance(4); air=true; advance(2);
        assert server.level.landings==checks : "stale active entry resumed on a different hull";
        VsPhysics.returned.accept(7); AirframeHealth.forget(7);
        var u=new CampaignUnit(); var l=server.level;
        l.fx.clear(); l.now=1;
        double full=u.kind.hp*CampaignSiege.TRANSPORT_HP;
        u.hp=full*.70; AiAirframes.campaign(l,u);
        l.now+=4; u.hp=full*.40; AiAirframes.campaign(l,u);
        assert l.fx.equals(List.of(FlightEffect.LIGHT_SMOKE,FlightEffect.SMOKE));
        System.out.println("PASS delayed mass sampling, supply smoke at 70% and 40%");
    }
}
"""


def main():
    src = JAVA.replace('@routing@', section('CraftSessions', 'private static CraftLease flight(', 'public static boolean service('))
    src = src.replace('@damage@', section('CraftSessions', 'public static void cannonDamage(', 'public static void damage('))
    src = src.replace('@smoke@', section('FlightEffect', 'public static final int LAUNCH', 'public static final double RANGE'))
    iff = (ROOT / 'compat/taov/TaovAllyIff.java').read_text('utf8')
    src = src.replace('@iff@', '\n'.join(re.search(r'public static boolean '+name+r'\(.*?\n    }', iff, re.S)[0]
                                       for name in ('isAircraft', 'isAircraftType')))
    src = src.replace('@airframes@', re.sub(r'(?m)^(?:package|import) .*\n', '', (CRAFT / 'AiAirframes.java').read_text('utf8')))
    src = re.sub(r'com\.yourname\.radaraddon\.(?:(?:campaign|vehicle\.wheel|compat\.taov)\.)?(?!CampaignKind)(?=[A-Z])|net\.minecraft\.core\.particles\.|@javax\.annotation\.Nullable ', '', src)
    cfg = (ROOT / 'campaign/CampaignSiege.java').read_text('utf8')
    src = src.replace('@transport@', re.search(r'static final int TRANSPORT_HP\s*=\s*\d+;', cfg)[0])
    with TemporaryDirectory() as out:
        probe = Path(out) / 'AiAirframes.java'
        probe.write_text(src, encoding='utf8')
        deps = [CRAFT / f'{name}.java' for name in ('AirframeHealth', 'DistressWindow', 'CrashRules')]
        deps += [ROOT / 'cannon' / f'{name}.java' for name in ('AircraftCannonProfile', 'CannonAmmo')]
        deps.append(ROOT / 'campaign/CampaignKind.java')
        deps += [ROOT / 'radionet' / f'{name}.java' for name in ('AirdropCatalog', 'AirSupportCatalog')]
        subprocess.run(['javac', '-J-Xmx128m', '-encoding', 'UTF-8', '-proc:none', '-d', out, probe, *deps], check=True)
        subprocess.run(['java', '-ea', '-Xmx96m', '-cp', out, 'com.yourname.radaraddon.testflight.craft.Check'], check=True)


if __name__ == '__main__':
    main()
