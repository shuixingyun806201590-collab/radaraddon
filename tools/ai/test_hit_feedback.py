"""Offline event routing and visual timing with a fake server and monotonic clock."""
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
STUBS = '''
import java.util.*;
record HitMarkerPacket(byte kind){static final byte HIT=0,VEHICLE_HIT=1,KILL=2;}
class Util {static long time; static long getMillis(){return time;}}
enum ArenaSide {NONE,BLUE}
class ArenaTeamRegistry {
    static ArenaSide sideOfShipRaw(long id){return id==93?ArenaSide.BLUE:ArenaSide.NONE;}
    static UUID side;
    static ArenaSide sideOfPlayerRaw(UUID id){return id.equals(side)?ArenaSide.BLUE:ArenaSide.NONE;}
}
class ServerLevel {
    List<ServerPlayer> players=new ArrayList<>();
    List<ServerPlayer> players(){return players;}
    ServerLevel getServer(){return this;}
    ServerLevel getPlayerList(){return this;}
    ServerPlayer getPlayer(UUID id){for(var p:players)if(id.equals(p.id))return p;return null;}
    long getGameTime(){return Util.time/50;}
}
class LivingEntity {
    ServerLevel world;long hull;
    LivingEntity(ServerLevel l){world=l;}
    Object level(){return world;}
    boolean isPassenger(){return hull>0;}
}
interface Enemy {}
interface OwnableEntity {UUID getOwnerUUID();}
class Mob extends LivingEntity {
    Mob(ServerLevel l){super(l);}
    Object getTarget(){return null;}
}
class Hostile extends Mob implements Enemy { Hostile(ServerLevel l){super(l);} }
class SoldierSide {static int ENEMY=0;}
class SoldierBody extends Mob {
    int side;
    SoldierBody(ServerLevel l,int side){super(l);this.side=side;}
    int side(){return side;}
}
class ServerPlayer extends LivingEntity {
    ServerPlayer(ServerLevel l,long h){super(l);hull=h;l.players.add(this);}
    UUID id=UUID.randomUUID();
    Object connection=this; int team;
    List<Byte> packets=new ArrayList<>();
    Integer getTeam(){return team;}
    UUID getUUID(){return id;}
    ServerLevel serverLevel(){return world;}
    boolean isSpectator(){return false;}
    boolean isAlliedTo(LivingEntity v){return v instanceof ServerPlayer p && team==p.team;}
}
record DamageSource(Object getDirectEntity,Object getEntity){}
record LivingDamageEvent(LivingEntity getEntity,DamageSource getSource,float getAmount,boolean isCanceled){}
record LivingDeathEvent(LivingEntity getEntity,DamageSource getSource,boolean isCanceled){}
class PlayerEvent {record PlayerLoggedOutEvent(ServerPlayer getEntity){}}
class ServerStoppedEvent{}
enum ShipDamageKind {BLOCKS,MASS_FRACTION,SINK}
class ShipDamageEvent {
    ServerLevel level;long attackerShipId,targetShipId,gameTime;
    ServerPlayer attackerPlayer;double amount=1;
    ShipDamageKind kind=ShipDamageKind.BLOCKS;
}
class ShipDamageEvents {
    static long launchAtHit(ServerLevel l,long id,long tick){return 0;}
    static long launchShipOf(Object value){return value instanceof Long a?a:0;}
}
class CampaignCombat {
    static UUID crew(ServerLevel l,long ship,long target,long time){return crew(l,ship);}
    static UUID crew(ServerLevel l,long ship){for(var p:l.players)if(p.hull==ship&&ship!=0)return p.id;return null;}
    static UUID owner(Object o){return o instanceof UUID id?id:o instanceof ServerPlayer p?p.id:null;}
}
class CampaignIntel {static long playerShip(ServerPlayer p){return p.hull;}}
class VsPhysics {static long seatedShip(LivingEntity e){return e.hull;}static long shipId(long id){return id;}}
class FarCoordEntityGuard {static boolean isForgeFakePlayer(LivingEntity e){return false;}}
class TaovFactionBridge {static String teamKey(ServerPlayer p){return "";}}
class TaovAllyIff {
    static boolean isFriendlyPlayer(ServerLevel l,long id,ServerPlayer p){return id==98;}
    static boolean isPlayerSideAi(ServerLevel l,long id){return id==97;}
}
class FriendlyArmor {static int armorSide(ServerLevel l,long id){return id==96?1:0;}}
record TargetIff(long id,int code){boolean friendly(ServerLevel l,long target){return target==95;}}
class ShipCores {static UUID ownerOf(ServerLevel l,long id){return id==94?l.players.get(0).id:null;}}
class PacketDistributor {
    static PacketDistributor PLAYER=new PacketDistributor();
    ServerPlayer with(java.util.function.Supplier<ServerPlayer> p){return p.get();}
}
class RadarAddonNetwork {
    static RadarAddonNetwork INSTANCE=new RadarAddonNetwork();
    void send(ServerPlayer p,HitMarkerPacket packet){p.packets.add(packet.kind());}
}
'''
TEST = '''
class Check {
    static int count;
    static void check(boolean ok){if(!ok)throw new AssertionError("case "+count);count++;}
    public static void main(String[] args){
        var l=new ServerLevel();
        var p=new ServerPlayer(l,1);ArenaTeamRegistry.side=p.id;
        var friend=new ServerPlayer(l,2);
        var other=new ServerPlayer(l,3); other.team=1;
        var e=new ShipDamageEvent();e.level=l;e.attackerShipId=1;e.targetShipId=10;
        HitMarkerServer.damage(e);
        for(Util.time=0;Util.time<60;Util.time++){HitMarkerServer.damage(e);check(p.packets.size()==1);}
        e.attackerPlayer=p;e.kind=ShipDamageKind.MASS_FRACTION;
        HitMarkerServer.damage(e);
        check(p.packets.equals(List.of((byte)1,(byte)1)));
        HitMarkerServer.vehicle(l,p.id,1,10,true);
        HitMarkerServer.vehicle(l,p.id,1,10,true);
        HitMarkerServer.vehicle(l,null,1,11,true);
        check(p.packets.equals(List.of((byte)1,(byte)1,(byte)2,(byte)2)));
        HitMarkerServer.pooled(10); HitMarkerServer.vehicle(l,p.id,1,10,true);
        check(p.packets.size()==5);
        Util.time+=59; HitMarkerServer.vehicle(l,p.id,1,12,false);
        check(p.packets.size()==5);
        Util.time++; p.packets.clear();
        for(long id:new long[]{0,1,2,93,94,95,96,97,98}){
            HitMarkerServer.vehicle(l,p.id,1,id,false); HitMarkerServer.vehicle(l,p.id,1,id,true);
            check(p.packets.isEmpty());
        }
        var shot=new DamageSource(null,p);
        for(var v:List.of(p,friend,new SoldierBody(l,1),new Mob(l))){
            HitMarkerServer.hit(new LivingDamageEvent(v,shot,1,false));
            HitMarkerServer.death(new LivingDeathEvent(v,shot,false));check(p.packets.isEmpty());
        }
        var enemy=new SoldierBody(l,0);
        HitMarkerServer.hit(new LivingDamageEvent(enemy,shot,0,false));
        HitMarkerServer.hit(new LivingDamageEvent(enemy,shot,2,true));
        HitMarkerServer.death(new LivingDeathEvent(enemy,shot,true));check(p.packets.isEmpty());
        for(var src:List.of(shot,new DamageSource(p.id,null),new DamageSource(1L,null))){
            for(var v:List.of(enemy,new Hostile(l),other)){
                Util.time+=60;
                HitMarkerServer.hit(new LivingDamageEvent(v,src,1,false));
                HitMarkerServer.death(new LivingDeathEvent(v,src,false));
                check(p.packets.equals(List.of((byte)0,(byte)2)));p.packets.clear();
            }
        }
        var state=new HitMarkerState();
        state.show(false,0);check(state.active(179)&&!state.active(180));
        state.show(true,200);state.show(false,400);
        check(state.kill() && state.active(559) && !state.active(560));
        check(state.allowSound(false,0)&&!state.allowSound(false,49)&&state.allowSound(false,50));
        check(state.allowSound(true,50)&&state.allowSound(true,50));
        p.packets.clear();
        for(int i=0;i<1100;i++)HitMarkerServer.vehicle(l,p.id,1,200+i,true);
        check(p.packets.size()==1100 && p.packets.stream().allMatch(k->k==2));
        HitMarkerServer.stop(null);
        HitMarkerServer.vehicle(l,p.id,1,1299,false);
        check(p.packets.get(1100)==1);
        HitMarkerServer.logout(new PlayerEvent.PlayerLoggedOutEvent(p));
        HitMarkerServer.vehicle(l,p.id,1,1299,false);
        check(p.packets.size()==1102);
        System.out.println("PASS "+count+" hit routing, suppression and timing checks");
    }
}
'''
def body(file):
    text = (ROOT / file).read_text(encoding="utf8")
    return re.sub(r"(?m)^(?:package |import |@Mod[.]).*\n|@SubscribeEvent(?:[(][^)]*[)])?\s*", "", text)


with TemporaryDirectory() as tmp:
    server = body("combat/HitMarkerServer.java")
    src = Path(tmp) / "HitMarkerServer.java"
    src.write_text(STUBS + server + body("client/HitMarkerState.java") + TEST, encoding="utf8")
    subprocess.run(["javac", "-J-Xmx128m", "-encoding", "UTF-8", src.name], cwd=tmp, check=True)
    subprocess.run(["java", "-Xmx64m", "Check"], cwd=tmp, check=True)
