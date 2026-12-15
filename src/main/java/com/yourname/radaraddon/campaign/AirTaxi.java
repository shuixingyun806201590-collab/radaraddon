package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.tac.*;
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
    private boolean notified,unload,ending;
    private AirTaxi(AirSupportSortie s){sortie=s;cabin=new AirLift(s.shipId);}
    private void destination(double x,double z,long now){
        cabin.resetSearch();
        goal=new TacV(x,0,z);pad=null;started=now;search=now;notified=false;
        id=Long.MIN_VALUE/2+now;unload=!riders.isEmpty();
    }
    private boolean settled(HeliPilot p){return pad!=null && p.settled(id);}
    public static String command(ServerPlayer player,int op,double x,double z){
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
            x=player.getX();z=player.getZ();
        }
        if(!Double.isFinite(x) || !Double.isFinite(z) || Math.hypot(x-player.getX(),z-player.getZ())>8192 ||
           !l.getWorldBorder().isWithinBounds(BlockPos.containing(x,0,z)))return "§e目的地超出范围";
        if(s.untilTick-now<600 && !pilot.carrying)return "§e油量不足";
        if(pilot.taxi==null)pilot.taxi=new AirTaxi(s);
        var trip=pilot.taxi;
        if(trip.riders.values().stream().anyMatch(seat->!seat.seated()))return "§e正在上下机";
        trip.destination(x,z,now);
        return "§aCH-53 正在寻找落点  "+(int)Math.floor(x)+"  "+(int)Math.floor(z);
    }
    private String board(ServerLevel l,HeliPilot p,ServerPlayer player){
        if(ending || unload || l.getGameTime()+600>=sortie.untilTick)return "§e运输机正在卸客或准备返航";
        if(player.isPassenger())return "§e已经乘坐载具";
        Object body=VsPhysics.loadedShipById(l,sortie.shipId);
        if(body==null || cabin.origin==null)return "§e运输机尚未就绪";
        for(int i=0;i<6;i++){
            DeckSpot spot=cabin.seat(l,body,i);
            if(spot==null || riders.values().stream().anyMatch(r->r.occupies(spot)))continue;
            Vec3 top=spot.top(body);
            if(!CampaignIntel.inWorld(top) || !l.getEntities(player,DeckSpot.space(top),e->e instanceof DeckSeat).isEmpty())continue;
            Vec3 at=AirLift.step(l,top,spot.normal(body),player,false);
            if(at==null || at.distanceToSqr(player.position())>10)continue;
            var seat=DeckSeat.mount(l,sortie.shipId,spot,player,player.position());
            if(seat==null)continue;
            seat.playerCabin();riders.put(player.getUUID(),seat);p.occupied(true);
            return "§a登机中 · 在地图或轮盘指定降落地点";
        }
        return "§e请靠近敞开的侧舱门或检查空位";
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
            ending=true;destination(pos.x,pos.z,now);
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
        if(down && !notified){
            message(l,unload?"CH-53 已落稳，正在下机":"CH-53 已落稳，靠近侧舱门后选择「登机」");
            notified=true;
        }else if(pad==null && (now-started)%300==299)message(l,"CH-53 正在寻找平地，可重新指定落点");
        for(var seat:riders.values()){
            if(unload && down || seat.descending())seat.release();else seat.renew();
        }
        if(riders.isEmpty() && unload && down){unload=false;}
    }
    private void message(ServerLevel l,String text){
        var owner=l.getServer().getPlayerList().getPlayer(sortie.owner);
        if(owner!=null)owner.displayClientMessage(Component.literal(text),false);
    }
}
