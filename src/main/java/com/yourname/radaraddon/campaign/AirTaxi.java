package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.tac.*;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.campaign.soldier.RegionSquads;
import net.minecraft.world.entity.LivingEntity;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.radionet.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** An explicit landing lease for the summoner. All checks and seat assignments run on the server. */
public final class AirTaxi {
    private final AirSupportSortie sortie;
    private final AirLift cabin;
    private final MarchWindow window=new MarchWindow();
    private final Map<UUID,DeckSeat> riders=new LinkedHashMap<>();
    private TacV goal,pad;
    private long id,search,started;
    private boolean notified,unload,ending,hover;
    // A pickup is one round of boarding. Only the caller can trigger takeoff.
    private boolean collecting;
    private TacV onward;
    private Set<String> selected=Set.of();
    private final Map<UUID,DeckSpot> waiting=new LinkedHashMap<>();
    private long boardedAt=-1,landedAt=-1;
    private void stopPickup(){
        collecting=false;waiting.clear();selected=Set.of();onward=null;boardedAt=landedAt=-1;
    }

    public static String automatic(ServerPlayer player,double x,double z,String groups){
        var s=AirSupportOps.ownedBy(player.getUUID());
        if(s==null || !"ch53-lift".equals(s.blueprint) || !s.dim.equals(player.serverLevel().dimension()))
            return "§e未找到运输机";
        HeliPilot pilot=HeliDriver.pilot(s.shipId);
        if(pilot==null || s.state!=AirSupportSortie.LOITER)return "§e运输机暂不可用";
        AirTaxi trip=pilot.taxi;
        if(!Double.isFinite(x) || !Double.isFinite(z) || Math.hypot(x-player.getX(),z-player.getZ())>8192 ||
            !player.serverLevel().getWorldBorder().isWithinBounds(BlockPos.containing(x,0,z)))return "§e目的地超出范围";
        if(trip!=null && trip.riders.containsKey(s.owner)){
            if(!trip.collecting)return command(player,1,x,z);
            trip.onward=new TacV(x,0,z);
            return "§a已更新目的地，等乘员坐稳后起飞";
        }
        return command(player,0,x,z,groups);
    }
    private boolean free(ServerLevel l,LivingEntity who,Object body,DeckSpot spot){
        if(spot==null || riders.values().stream().anyMatch(r->r.occupies(spot)))return false;
        Vec3 top=spot.top(body);
        return CampaignIntel.inWorld(top) && l.getEntities(who,DeckSpot.space(top),e->e instanceof DeckSeat).isEmpty();
    }
    private void gather(ServerLevel l,Object body,ServerPlayer owner,long now){
        var candidates=RegionSquads.passengers(l,sortie.owner,selected,owner.position()).iterator();
        for(int i=0;i<6 && candidates.hasNext();i++){
            DeckSpot spot=cabin.seat(l,body,i);
            if(!free(l,owner,body,spot))continue;
            if(AirLift.step(l,spot.top(body),spot.normal(body),owner,false)==null)continue;
            waiting.put(candidates.next().getUUID(),spot);
        }
        boardedAt=now;
        message(l,"已登机 · 等待 "+waiting.size()+" 名步兵，坐稳后自动起飞");
    }
    private void pickup(ServerLevel l,Object body,HeliPilot pilot,long now){
        if(landedAt<0)landedAt=now;
        ServerPlayer owner=l.getServer().getPlayerList().getPlayer(sortie.owner);
        if(owner==null || owner.serverLevel()!=l || !owner.isAlive() || owner.isSpectator()){
            stopPickup();unload=true;return;
        }
        if(!riders.containsKey(sortie.owner)){
            if(boardedAt>=0 || now-landedAt>=1200){
                stopPickup();unload=true;message(l,"接送取消 · 未等到召唤者");return;
            }
            if((now-landedAt)%5!=0)return;
            board(l,pilot,owner);
            if(!riders.containsKey(sortie.owner)){
                if((now-landedAt)%100==0)message(l,"已落稳 · 靠近机舱自动登机  "+(int)Math.floor(pad.x)+"  "+(int)Math.floor(pad.z));
                return;
            }
        }
        if(boardedAt<0)gather(l,body,owner,now);
        if(now-boardedAt>=400 && !waiting.isEmpty()){
            message(l,waiting.size()+" 名步兵未赶到，留在原地");waiting.clear();
        }
        if((now-boardedAt)%4==0)for(var it=waiting.entrySet().iterator();it.hasNext();){
            var e=it.next();
            if(!(l.getEntity(e.getKey()) instanceof FriendlySoldier soldier) ||
                !RegionSquads.eligibleForPickup(soldier,sortie.owner)){it.remove();continue;}
            DeckSpot spot=e.getValue();
            if(!free(l,soldier,body,spot)){it.remove();continue;}
            Vec3 step=AirLift.step(l,spot.top(body),spot.normal(body),soldier,false);
            if(step==null)continue;
            soldier.meetTransport(step,now+12);
            if(soldier.distanceToSqr(step)>9)continue;
            DeckSeat seat=DeckSeat.boardCabin(l,sortie.shipId,spot,soldier,step);
            if(seat!=null){riders.put(e.getKey(),seat);it.remove();}
        }
        if(!waiting.isEmpty() || riders.values().stream().anyMatch(r->!r.seated()))return;
        TacV next=onward,here=pad;
        stopPickup();
        if(next==null){
            destination(here.x,here.z,now);
            pad=here.add(new TacV(0,18,0));unload=false;hover=true;
            message(l,"已起飞 · 悬停待命，在战术地图点「CH-53 接送」指定目的地");
        }else{
            destination(next.x,next.z,now);
            message(l,"全员坐稳 · "+riders.size()+" 人起飞");
        }
    }
    private AirTaxi(AirSupportSortie s){sortie=s;cabin=new AirLift(s.shipId);}
    private void destination(double x,double z,long now){
        cabin.resetSearch();hover=false;
        goal=new TacV(x,0,z);pad=null;started=now;search=now;notified=false;
        id=Long.MIN_VALUE/2+now*4;unload=!riders.isEmpty();
    }
    private boolean settled(HeliPilot p){return !hover && pad!=null && p.settled(id);}
    public static String command(ServerPlayer player,int op,double x,double z){
        return command(player,op,op==0?player.getX():x,op==0?player.getZ():z,"");
    }
    private static String command(ServerPlayer player,int op,double x,double z,String groups){
        if(!player.isAlive() || player.isSpectator())return "§e当前无法乘机";
        ServerLevel l=player.serverLevel();
        AirSupportSortie s=AirSupportOps.ownedBy(player.getUUID());
        if(op==2 || op==3){
            // A teammate can choose to board a nearby aircraft, but cannot redirect it.
            ServerPlayer owner;
            for(var f:AirSupportOps.all()){
                if(!"ch53-lift".equals(f.blueprint) || !l.dimension().equals(f.dim))continue;
                HeliPilot p=HeliDriver.pilot(f.shipId);
                if(p==null || p.taxi==null)continue;
                AirTaxi trip=p.taxi;
                if(op==3 && trip.riders.containsKey(player.getUUID())){
                    if(!trip.settled(p))return "§e请等运输机落稳后下机";
                    if(trip.collecting && f.owner.equals(player.getUUID())){
                        trip.stopPickup();trip.unload=true;
                    }
                    trip.riders.get(player.getUUID()).release();
                    return "§a正在下机";
                }
                owner=l.getServer().getPlayerList().getPlayer(f.owner);
                if(op!=2 || owner==null || owner!=player && !owner.isAlliedTo(player) || !trip.settled(p))continue;
                if(trip.pad.sub(new TacV(player.getX(),player.getY(),player.getZ())).len()>16)continue;
                return trip.board(l,p,player);
            }
            return op==2?"§e请到已落稳的己方 CH-53 侧舱门登机":"§e当前没有乘机";
        }
        if(s==null || !"ch53-lift".equals(s.blueprint) || !l.dimension().equals(s.dim))return "§e请先召唤 CH-53 运输机";
        HeliPilot pilot=HeliDriver.pilot(s.shipId);
        long now=l.getGameTime();
        if(pilot==null || !pilot.transport() || s.state!=AirSupportSortie.LOITER)return "§e运输机暂不可用";
        if(pilot.taxi==null && pilot.carrying)return "§e请先等步兵下机";
        if(op==4){
            if(pilot.taxi!=null){
                if(!pilot.taxi.riders.isEmpty())return "§e请先让乘员下机";
                pilot.taxi.close(l,pilot);
            }
            return "§a已交还区域指挥";
        }
        if(op!=0 && op!=1)return "§c无效运输指令";
        if(op==0){
            if(player.isPassenger())return "§e已在载具上，请指定目的地";
            if(pilot.taxi!=null && !pilot.taxi.riders.isEmpty())return "§e请等乘员下机";
        }
        if(!Double.isFinite(x) || !Double.isFinite(z) || Math.hypot(x-player.getX(),z-player.getZ())>8192 ||
           !l.getWorldBorder().isWithinBounds(BlockPos.containing(x,0,z)))return "§e目的地超出范围";
        if(s.untilTick-now<600 && !pilot.carrying)return "§e油量不足";
        if(pilot.taxi==null)pilot.taxi=new AirTaxi(s);
        var trip=pilot.taxi;
        if(trip.riders.values().stream().anyMatch(seat->!seat.seated()))return "§e正在上下机";
        if(trip.ending)return "§e运输机准备返航";
        trip.stopPickup();
        if(op==0){
            trip.destination(player.getX(),player.getZ(),now);
            trip.collecting=true;
            if(!groups.isEmpty())trip.selected=new HashSet<>(Arrays.asList(groups.split(",")));
            if(Math.hypot(x-player.getX(),z-player.getZ())>16){
                trip.onward=new TacV(x,0,z);
                return "§aCH-53 来接你和步兵 · 目的地 "+(int)Math.floor(x)+"  "+(int)Math.floor(z);
            }
            return "§aCH-53 来接你和步兵 · 靠近机舱自动登机，起飞后悬停";
        }
        trip.destination(x,z,now);
        return "§aCH-53 正在寻找落点  "+(int)Math.floor(x)+"  "+(int)Math.floor(z);
    }
    private String board(ServerLevel l,HeliPilot p,ServerPlayer player){
        if(ending || unload || l.getGameTime()+600>=sortie.untilTick)return "§e运输机正在卸客或准备返航";
        if(player.isPassenger())return "§e已经乘坐载具";
        Object body=VsPhysics.loadedShipById(l,sortie.shipId);
        if(body==null || cabin.origin==null)return "§e运输机尚未就绪";
        if(collecting && !sortie.owner.equals(player.getUUID()) && !riders.containsKey(sortie.owner))
            return "§e请等召唤者先登机";
        DeckSpot best=null;
        Vec3 entry=null;
        double nearest=100;
        for(int i=0;i<6;i++){
            DeckSpot spot=cabin.seat(l,body,i);
            if(!free(l,player,body,spot) || waiting.containsValue(spot))continue;
            Vec3 top=spot.top(body);
            Vec3 at=AirLift.step(l,top,spot.normal(body),player,false);
            if(at==null || Math.abs(player.getY()-at.y)>3.5)continue;
            double d=at.distanceToSqr(player.position());
            if(d>nearest || top.distanceToSqr(player.position())>121)continue;
            best=spot;nearest=d;entry=d<=9?player.position():at;
        }
        if(best==null)return "§e请靠近机舱，或检查空位";
        DeckSeat seat=DeckSeat.mount(l,sortie.shipId,best,player,entry);
        if(seat==null)return "§e暂时无法登机";
        seat.playerCabin();riders.put(player.getUUID(),seat);p.occupied(true);
        return collecting?"§a正在登机，坐稳后自动起飞":"§a登机中 · 在地图或轮盘指定降落地点";
    }
    public void close(ServerLevel l,HeliPilot p){
        window.begin();window.finish(l);
        riders.values().forEach(DeckSeat::release);
        riders.clear();p.occupied(false);p.assign(null);p.taxi=null;
    }
    public void tick(ServerLevel l,Object ship,HeliPilot p){
        long now=l.getGameTime();
        riders.entrySet().removeIf(e->!e.getValue().isAlive() || !e.getValue().isVehicle());
        p.occupied(!riders.isEmpty());
        if(riders.isEmpty() && (ending || now>=sortie.untilTick-600)){close(l,p);return;}
        Vec3 pos=VsPhysics.worldPos(ship);
        if(pos==null)return;
        if(!ending && now>=sortie.untilTick-600){
            ending=true;stopPickup();destination(pos.x,pos.z,now);
        }
        if(cabin.origin==null){
            BlockPos flight=TaovAirFlightBridge.flightBlock(l,ship);
            if(flight==null)return;
            cabin.origin=flight.north(5);
        }
        if(now%5==0){
            window.begin();
            TacV here=new TacV(pos.x,0,pos.z),to=(pad==null?goal:pad).sub(here).flat();
            for(int d=0;d<=96;d+=32){
                TacV q=here.add(to.unit().scale(Math.min(to.len(),d)));
                window.request(l,q.x,q.z);if(d>=to.len())break;
            }
            window.finish(l);
            if(pad==null && now>=search && goal.sub(here).len()<85){
                pad=cabin.findPad(l,ship,goal);search=now+10;
                if(pad!=null)id++;
            }
        }
        p.assign(new HeliOrder(id,pad==null?goal:pad,"接送",0,1,0,pad==null?Double.NaN:pad.y,26,now+35));
        boolean down=settled(p);
        if(down && collecting){
            pickup(l,ship,p,now);
            down=settled(p); // The pickup may have started a new leg on this tick.
        }else if(down && !notified){
            message(l,unload?"CH-53 已落稳，正在下机":"CH-53 已落稳，靠近侧舱门后选择「登机」");
            notified=true;
        }else if(pad==null && (now-started)%300==299)message(l,"CH-53 正在寻找平地，可重新指定落点");
        for(var seat:riders.values()){
            if(unload && down || seat.descending())seat.release();else seat.renew();
        }
        if(riders.isEmpty() && unload && down){close(l,p);}
    }
    private void message(ServerLevel l,String text){
        var owner=l.getServer().getPlayerList().getPlayer(sortie.owner);
        if(owner!=null)owner.displayClientMessage(Component.literal(text),false);
    }
}
