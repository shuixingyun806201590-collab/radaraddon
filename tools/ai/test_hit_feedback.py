"""Offline event routing and visual timing with a fake server and monotonic clock."""
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
STUBS = '''
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
class FriendlyByteBuf {
    byte kind;String name;
    void writeByte(byte value){kind=value;}byte readByte(){return kind;}
    void writeUtf(String value,int max){if(value.length()>max)throw new AssertionError();name=value;}
    String readUtf(int max){if(name.length()>max)throw new AssertionError();return name;}
}
enum Dist {CLIENT}
class DistExecutor {static void unsafeRunWhenOn(Dist d,Supplier<Runnable> action){action.get().run();}}
class NetworkEvent {static class Context {
    boolean handled;
    void enqueueWork(Runnable work){work.run();}void setPacketHandled(boolean ok){handled=ok;}
}}
class HitMarkerHud {
    static HitMarkerPacket last;
    static void receive(byte kind,String name){last=new HitMarkerPacket(kind,name);}
}
class Util {static long time; static long getMillis(){return time;}}
enum ArenaSide {NONE,BLUE}
class ArenaTeamRegistry {
    static ArenaSide sideOfShipRaw(long id){return id==93?ArenaSide.BLUE:ArenaSide.NONE;}
    static Set<UUID> blue=new HashSet<>();
    static ArenaSide sideOfPlayerRaw(UUID id){return blue.contains(id)?ArenaSide.BLUE:ArenaSide.NONE;}
}
class ServerLevel {
    List<ServerPlayer> players=new ArrayList<>();
    int scans;
    List<ServerPlayer> players(){scans++;return players;}
    ServerLevel getServer(){return this;}
    ServerLevel getPlayerList(){return this;}
    ServerPlayer getPlayer(UUID id){for(var p:players)if(id.equals(p.id))return p;return null;}
    long getGameTime(){return Util.time/50;}
}
class LivingEntity {
    ServerLevel world;long hull;
    UUID id=UUID.randomUUID();String name="";
    LivingEntity(ServerLevel l){world=l;}
    UUID getUUID(){return id;}
    boolean hasCustomName(){return !name.isEmpty();}
    LivingEntity getName(){return this;}String getString(){return name;}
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
class SoldierSide {static final int ENEMY=0, FRIENDLY=1;}
class SoldierBody extends Mob {
    int side;
    SoldierBody(ServerLevel l,int side){super(l);this.side=side;}
    int side(){return side;}
}
class ServerPlayer extends LivingEntity {
    ServerPlayer(ServerLevel l,long h){super(l);hull=h;l.players.add(this);}
    Object connection=this; Integer team;String faction="";
    boolean spectator,fake,alive=true;
    List<CampaignKillPacket> rewards=new ArrayList<>();
    List<Byte> packets=new ArrayList<>();
    String lastName;
    Integer getTeam(){return team;}
    ServerLevel serverLevel(){return world;}
    boolean isSpectator(){return spectator;}
    boolean isAlive(){return alive;}
    boolean isAlliedTo(LivingEntity v){return v instanceof ServerPlayer p && team!=null && team.equals(p.team);}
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
class VsPhysics {
    static long seatedShip(LivingEntity e){return e.hull;}static long shipId(long id){return id;}
    static Object loadedShipById(ServerLevel l,long id){return id;}
    static String shipName(Object hull){return hull!=null && hull.equals(2L)?"银浪":"";}
}
class AiInfoName {static String of(Object hull){return Long.valueOf(97).equals(hull)?"护卫队":"";}}
class FarCoordEntityGuard {static boolean isForgeFakePlayer(ServerPlayer p){return p.fake;}}
class TaovFactionBridge {static String teamKey(ServerPlayer p){return p.faction;}}
class TaovAllyIff {
    static boolean isFriendlyPlayer(ServerLevel l,long id,ServerPlayer p){return !p.alive || id==98;}
    static boolean isPlayerSideAi(ServerLevel l,long id){return id==97;}
}
class FriendlyArmor {static int armorSide(ServerLevel l,long id){return id==96?1:0;}}
record TargetIff(long id,int code){
    boolean friendly(ServerLevel l,long target){return id==1 && target==95 || code>0 && target==code;}
}
class ShipCores {static UUID ownerOf(ServerLevel l,long id){return id==94?l.players.get(0).id:null;}}
class PacketDistributor {
    static PacketDistributor PLAYER=new PacketDistributor();
    ServerPlayer with(java.util.function.Supplier<ServerPlayer> p){return p.get();}
}
class RadarAddonNetwork {
    static RadarAddonNetwork INSTANCE=new RadarAddonNetwork();
    void send(ServerPlayer p,HitMarkerPacket packet){p.packets.add(packet.kind());p.lastName=packet.unitName();}
}
class BlockPos {}
class ReplayCombatHooks {static void taov(ServerLevel l,long id,BlockPos p,Object reason){}}
class AiCombatMass {static boolean isTaovAi(long id){return false;}}
class CampaignRuntime {
    static boolean enabled(ServerLevel l){return true;}
    static CampaignUnit unit(ServerLevel l,long id){return null;}
}
class Board {
    public boolean isFriendly,hired;
    public String type="ship",name="巡逻队";
    public Map<UUID,Double> contribution=new HashMap<>();
}
record CampaignKillPacket(byte kind,byte visual,boolean assist,int money,int rp) {
    static byte visual(CampaignUnit unit){return 3;}
    static boolean battleship(String name){return false;}
}
class CampaignNetwork {static void sendKill(ServerPlayer p,CampaignKillPacket packet){p.rewards.add(packet);}}
class DispatchCombat {
    static int kills,lost;
    static void supportLost(ServerLevel l,long id){lost++;}
    static void kill(ServerLevel l,byte visual,UUID id){kills++;}
}
class DispatchLoss {
    static int count;
    static String armor(String blueprint){return "";}
    static void nativeKill(ServerLevel l,long id,byte visual,String label,UUID top,BlockPos pos){
        count++;if(top!=null) DispatchCombat.kill(l,visual,top);
    }
    static void campaign(ServerLevel l,CampaignUnit u,UUID id){count++;}
}
class CompoundTag {
    void putUUID(String k,UUID v){}void putInt(String k,int v){}void putLong(String k,long v){}
    void putBoolean(String k,boolean v){}long getLong(String k){return 0;}
}
class CampaignSavedData {
    int clock;boolean dirty;
    Map<UUID,Map<Long,CompoundTag>> intel=new HashMap<>();
    Map<UUID,CompoundTag> rewards=new HashMap<>();
    Map<Integer,Object> nodes=new HashMap<>();
    Map<String,Integer> config=Map.of("x_cheques",100,"x_rp",20);
    void setDirty(){dirty=true;}
}
class CampaignAce {static String CALLSIGN="王牌";static int REWARD_MULT=3;static void downed(ServerLevel l,CampaignUnit u){}}
class CampaignFront {static boolean nukeBomber(CampaignSavedData d,CampaignUnit u){return false;}}
class NukeMission {static int KILL_MULT=3;}
class AirMission {int role;static int SUPPORT=1;}
class CampaignTargetNotice {static int SUPPORT=1;static byte kind(int k){return (byte)k;}static String label(int k){return "运输机";}}
enum CampaignKind {SHIP,FIGHTER,BOMBER,HELI,RADAR,COMMAND,SUPPLY,ASM,ENGINEER,CIWS,TRUCK,ARMOR;String rewardKey(){return "x";}}
class CampaignUnit {
    UUID id=UUID.randomUUID();long shipId,contact;int node,hp,code;
    boolean settled,destroyed,radiating,ace;
    CompoundTag pending;AirMission air;CampaignKind kind=CampaignKind.SHIP;
    String blueprint="unit:护卫队";Map<UUID,Double> damage=new HashMap<>();
    CampaignUnit(long hull,ServerPlayer p){shipId=hull;if(p!=null)damage.put(p.id,3.0);}
}
class CampaignIff {
    static TargetIff station(ServerLevel l,CampaignUnit u){return new TargetIff(u.shipId,u.code);}
    static boolean hostile(ServerLevel l,CampaignSavedData d,Object node,TargetIff station,ServerPlayer p){
        return p!=null && p.alive && !p.spectator && !station.friendly(l,p.hull);
    }
}
'''
TEST = '''
class Check {
    static int count;
    static void check(boolean ok){if(!ok)throw new AssertionError("case "+count);count++;}
    static void wire(){
        for(byte kind=-1;kind<=5;kind++){
            var packet=new HitMarkerPacket(kind," §c巡逻队\\n ");
            var buf=new FriendlyByteBuf();
            HitMarkerPacket.encode(packet,buf);
            check((buf.name!=null)==(kind==4));
            var copy=HitMarkerPacket.decode(buf);
            check(copy.equals(packet)&&copy.unitName().equals(kind==4?"巡逻队":""));
            var ctx=new NetworkEvent.Context();HitMarkerHud.last=null;
            HitMarkerPacket.handle(copy,()->ctx);
            check(ctx.handled && (kind>=0&&kind<=4?copy.equals(HitMarkerHud.last):HitMarkerHud.last==null));
        }
        check(new HitMarkerPacket((byte)4,"海".repeat(47)+"🌊").unitName().length()==47);
        check(new HitMarkerPacket((byte)4,null).unitName().isEmpty());
    }
    static void campaign(ServerLevel l,ServerPlayer p,ServerPlayer friend){
        p.packets.clear();
        var d=new CampaignSavedData();
        var board=new Board();
        board.isFriendly=true;board.contribution.put(p.id,12.0);
        KillFeed.onAiDestroyed(l,board,"NO_MASS",null,34);
        check(p.packets.equals(List.of((byte)4))&&p.lastName.equals("巡逻队")&&DispatchCombat.lost==1);
        board.isFriendly=false;
        KillFeed.onAiDestroyed(l,board,"NO_MASS",null,34);
        board.hired=true;KillFeed.onAiDestroyed(l,board,"NO_MASS",null,35);
        check(p.packets.size()==2 && p.packets.get(1)==4 && p.rewards.isEmpty()&&DispatchCombat.kills==0);
        board.hired=false;
        KillFeed.pooled(95);KillFeed.onAiDestroyed(l,board,"NO_MASS",null,95);
        check(p.packets.get(2)==4 && p.rewards.isEmpty()&&DispatchCombat.kills==0);
        KillFeed.pooled(96);
        var ally=new CampaignUnit(96,p);CampaignRewards.destroyed(l,d,ally);CampaignRewards.destroyed(l,d,ally);
        check(ally.settled&&ally.destroyed&&d.dirty&&p.packets.size()==4&&p.packets.get(3)==4&&p.lastName.equals("舰船"));
        var station=new CampaignUnit(0,p);station.code=1;
        CampaignRewards.destroyed(l,d,station);
        check(p.packets.get(4)==4&&p.rewards.isEmpty()&&d.rewards.isEmpty()&&DispatchCombat.kills==0);
        var enemy=new CampaignUnit(70,p);enemy.damage.put(friend.id,1.0);
        CampaignRewards.destroyed(l,d,enemy);
        KillFeed.onAiDestroyed(l,board,"NO_MASS",null,70);
        check(p.packets.size()==6&&p.packets.get(5)==2&&p.rewards.size()==1&&!p.rewards.get(0).assist());
        check(d.rewards.size()==2&&p.rewards.get(0).money()==75&&p.rewards.get(0).rp()==15&&DispatchCombat.kills==1);
        check(friend.rewards.size()==1&&friend.rewards.get(0).assist()&&friend.rewards.get(0).money()==25);
        CampaignRewards.destroyed(l,d,new CampaignUnit(0,p));
        KillFeed.onAiDestroyed(l,board,"NO_MASS",null,71);
        check(p.packets.size()==8&&p.packets.get(6)==2&&p.packets.get(7)==2&&DispatchCombat.kills==3);
        var mixed=new CampaignUnit(0,p);mixed.code=2;mixed.damage.put(friend.id,1.0);
        CampaignRewards.destroyed(l,d,mixed);
        check(friend.rewards.size()==1&&d.rewards.size()==4&&DispatchCombat.kills==4);
        int before=DispatchLoss.count;CampaignRewards.destroyed(l,d,new CampaignUnit(0,null));
        check(DispatchLoss.count==before+1&&DispatchCombat.kills==4);
        // The launch hull, not the now dismounted player's position, supplied the IFF match.
        p.hull=0;KillFeed.pooled(95);Util.time+=60;p.packets.clear();
        HitMarkerServer.vehicle(l,p.id,1,95,false);
        CampaignRewards.destroyed(l,d,new CampaignUnit(95,p));
        check(p.packets.equals(List.of((byte)3,(byte)4))&&d.rewards.size()==4&&DispatchCombat.kills==4);
        KillFeed.pooled(95);p.packets.clear();
        HitMarkerServer.vehicle(l,p.id,1,95,true);
        Util.time+=100;KillFeed.onAiDestroyed(l,board,"NO_MASS",null,95);
        check(p.packets.equals(List.of((byte)4))&&DispatchCombat.kills==4);
        KillFeed.pooled(95);
        KillFeed.onAiDestroyed(l,board,"NO_MASS",null,95);
        check(p.packets.equals(List.of((byte)4,(byte)2))&&DispatchCombat.kills==5);
        p.hull=1;
    }
    public static void main(String[] args){
        wire();
        var l=new ServerLevel();
        var p=new ServerPlayer(l,1);ArenaTeamRegistry.blue.add(p.id);
        var friend=new ServerPlayer(l,2);p.team=friend.team=1;friend.name="小满";
        var other=new ServerPlayer(l,3); other.team=2;
        var e=new ShipDamageEvent();e.level=l;e.attackerShipId=1;e.targetShipId=10;
        HitMarkerServer.damage(e);
        for(Util.time=0;Util.time<60;Util.time++){HitMarkerServer.damage(e);check(p.packets.size()==1);}
        check(l.scans==2);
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
        for(long id:new long[]{0,1}){
            HitMarkerServer.vehicle(l,p.id,1,id,false); HitMarkerServer.vehicle(l,p.id,1,id,true);
            check(p.packets.isEmpty());
        }
        HitMarkerServer.vehicle(l,p.id,1,19,false);
        HitMarkerServer.vehicle(l,p.id,1,2,false);
        HitMarkerServer.vehicle(l,p.id,1,2,false);
        check(p.packets.equals(List.of((byte)1,(byte)3)));p.packets.clear();
        for(long id:new long[]{2,93,94,95,96,97,98}){
            Util.time+=60;
            HitMarkerServer.vehicle(l,p.id,1,id,false);HitMarkerServer.vehicle(l,p.id,1,id,true);
            HitMarkerServer.vehicle(l,p.id,1,id,true);
            check(p.packets.equals(List.of((byte)3,(byte)4))&&!p.lastName.isEmpty());
            if(id==2)check(p.lastName.equals("银浪"));
            if(id==97)check(p.lastName.equals("护卫队"));
            p.packets.clear();
        }
        var shot=new DamageSource(null,p);
        var spectator=new ServerPlayer(l,0);spectator.spectator=true;
        var fake=new ServerPlayer(l,0);fake.fake=true;
        for(var v:List.of(p,spectator,fake,new SoldierBody(l,-1),new Mob(l))){
            HitMarkerServer.hit(new LivingDamageEvent(v,shot,1,false));
            HitMarkerServer.death(new LivingDeathEvent(v,shot,false));check(p.packets.isEmpty());
        }
        var arena=new ServerPlayer(l,0);ArenaTeamRegistry.blue.add(arena.id);
        var faction=new ServerPlayer(l,0);p.faction=faction.faction="river";
        var passenger=new Hostile(l);passenger.hull=95;
        for(var v:List.of(friend,new SoldierBody(l,1),arena,faction,passenger)){
            Util.time+=60;
            HitMarkerServer.hit(new LivingDamageEvent(v,shot,1,false));
            HitMarkerServer.death(new LivingDeathEvent(v,shot,false));
            HitMarkerServer.death(new LivingDeathEvent(v,shot,false));
            check(p.packets.equals(List.of((byte)3,(byte)4)));p.packets.clear();
            if(v==friend)check(p.lastName.equals("小满"));
            if(v instanceof SoldierBody)check(p.lastName.equals("步兵"));
        }
        p.team=null;p.faction="";ArenaTeamRegistry.blue.clear();
        HitMarkerServer.death(new LivingDeathEvent(new ServerPlayer(l,0),shot,false));
        HitMarkerServer.death(new LivingDeathEvent(new Hostile(l),shot,false));
        check(p.packets.equals(List.of((byte)2,(byte)2)));p.packets.clear();
        p.team=1;
        var enemy=new SoldierBody(l,0);
        HitMarkerServer.hit(new LivingDamageEvent(enemy,shot,0,false));
        HitMarkerServer.hit(new LivingDamageEvent(enemy,shot,2,true));
        HitMarkerServer.death(new LivingDeathEvent(enemy,shot,true));check(p.packets.isEmpty());
        for(var src:List.of(shot,new DamageSource(p.id,null),new DamageSource(1L,null))){
            for(var v:List.of(enemy,new Hostile(l),other)){
                Util.time+=1000;
                HitMarkerServer.hit(new LivingDamageEvent(v,src,1,false));
                HitMarkerServer.death(new LivingDeathEvent(v,src,false));
                HitMarkerServer.death(new LivingDeathEvent(v,src,false));
                check(p.packets.equals(List.of((byte)0,(byte)2)));p.packets.clear();
            }
        }
        campaign(l,p,friend);
        var state=new HitMarkerState();
        state.show(HitMarkerPacket.HIT,0);check(state.active(179)&&!state.active(180));
        state.show(HitMarkerPacket.KILL,200);state.show(HitMarkerPacket.HIT,400);
        check(state.kill() && state.active(559) && !state.active(560));
        check(state.allowSound((byte)0,0)&&!state.allowSound((byte)0,49)&&state.allowSound((byte)0,50));
        check(state.allowSound((byte)2,50)&&state.allowSound((byte)2,50));
        check(state.allowSound((byte)3,50)&&!state.allowSound((byte)3,99)&&state.allowSound((byte)4,99));
        check(state.scheduleKill(100)==0&&state.killPitch()==1);
        check(state.scheduleKill(100)==64&&state.killPitch()>1&&state.scheduleKill(100)==128);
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
    packet = body("network/HitMarkerPacket.java").replace("public record HitMarkerPacket", "record HitMarkerPacket")
    packet = packet.replace("com.yourname.radaraddon.client.HitMarkerHud", "HitMarkerHud")
    feed = body("campaign/KillFeed.java").replace("public final class KillFeed", "final class KillFeed")
    feed = re.sub(r"(?:net\.minecraftforge\.event\.server|com\.yourname\.radaraddon\.(?:observer|munitions))\.", "", feed)
    rewards = body("campaign/CampaignRewards.java").split("public record Balance")[0] + "}\n"
    rewards = rewards.replace("public final class CampaignRewards", "final class CampaignRewards")
    src = Path(tmp) / "HitMarkerServer.java"
    src.write_text(STUBS + packet + server + feed + rewards + body("client/HitMarkerState.java") + TEST, encoding="utf8")
    subprocess.run(["javac", "-J-Xmx128m", "-encoding", "UTF-8", src.name], cwd=tmp, check=True)
    subprocess.run(["java", "-Xmx64m", "Check"], cwd=tmp, check=True)
