package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.tac.*;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.campaign.soldier.RegionSquads;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.radionet.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** A map click is always a landing order. Players walk on the VS deck, only infantry use seats. */
public final class AirTaxi {
    private final AirSupportSortie sortie;
    private final AirLift cabin;
    private final MarchWindow window=new MarchWindow();
    private final Map<UUID,DeckSeat> riders=new LinkedHashMap<>();
    private final Map<UUID,DeckSpot> waiting=new LinkedHashMap<>();
    private Set<String> selected=Set.of();
    private TacV goal,pad;
    private long id=Long.MIN_VALUE/2,search,started,boardedAt=-1;
    private int insideTicks,outsideTicks;
    private boolean notified,ending,departed,hover,unloading;

    private AirTaxi(AirSupportSortie s){sortie=s;cabin=new AirLift(s.shipId);}
    private void resetBoarding(){
        waiting.clear();boardedAt=-1;insideTicks=outsideTicks=0;
    }
    private void destination(double x,double z,long now){
        resetBoarding();cabin.resetSearch();
        goal=new TacV(x,0,z);pad=null;search=started=now;notified=hover=false;id++;
    }
    public static boolean aboard(ServerPlayer player){
        var s=AirSupportOps.ownedBy(player.getUUID());
        if(s==null || !"ch53-lift".equals(s.blueprint) || !s.dim.equals(player.serverLevel().dimension()))return false;
        HeliPilot pilot=HeliDriver.pilot(s.shipId);
        if(pilot==null || pilot.taxi==null || pilot.taxi.cabin.origin==null)return false;
        Object body=VsPhysics.loadedShipById(player.serverLevel(),s.shipId);
        return body!=null && pilot.taxi.cabin.inCabin(body,player,false);
    }
    public static String command(ServerPlayer player,int op,double x,double z){
        if(op==0)return land(player,player.getX(),player.getZ(),"");
        if(op==1)return land(player,x,z,"");
        if(op!=4)return "§e请从侧舱门自由上下机";
        AirSupportSortie s=AirSupportOps.ownedBy(player.getUUID());
        if(s==null || !"ch53-lift".equals(s.blueprint) || !s.dim.equals(player.serverLevel().dimension()))return "§e未找到运输机";
        HeliPilot p=HeliDriver.pilot(s.shipId);
        if(p==null)return "§e运输机暂不可用";
        if(p.carrying)return "§e请等乘员下机";
        if(p.taxi!=null)p.taxi.close(player.serverLevel(),p);
        return "§a已交还区域指挥";
    }
    public static String land(ServerPlayer player,double x,double z,String groups){
        if(!player.isAlive() || player.isSpectator())return "§e当前无法指挥";
        ServerLevel l=player.serverLevel();
        AirSupportSortie s=AirSupportOps.ownedBy(player.getUUID());
        if(s==null || !"ch53-lift".equals(s.blueprint) || !s.dim.equals(l.dimension()))return "§e请先召唤 CH-53";
        HeliPilot pilot=HeliDriver.pilot(s.shipId);
        if(pilot==null || !pilot.transport() || s.state!=AirSupportSortie.LOITER)return "§e运输机暂不可用";
        if(!Double.isFinite(x) || !Double.isFinite(z) || Math.hypot(x-player.getX(),z-player.getZ())>8192 ||
           !l.getWorldBorder().isWithinBounds(BlockPos.containing(x,0,z)))return "§e落点超出范围";
        long now=l.getGameTime();
        if(s.untilTick-now<=600)return "§e油量不足，正在返航";
        if(pilot.taxi==null){
            if(pilot.carrying)return "§e请先等步兵下机";
            pilot.taxi=new AirTaxi(s);
        }
        AirTaxi t=pilot.taxi;
        if(t.ending)return "§e运输机准备返航";
        if(t.unloading || t.boardedAt>=0 || t.insideTicks>0 || t.riders.values().stream().anyMatch(seat->!seat.seated()))
            return "§e正在上下机，请等乘员就绪";
        t.selected=groups.isEmpty()?Set.of():new HashSet<>(Arrays.asList(groups.split(",")));
        t.destination(x,z,now);
        return "§aCH-53 正在前往落点  "+(int)Math.floor(x)+"  "+(int)Math.floor(z);
    }

    /** Never book a seat that overlaps a player or another rider. */
    private boolean free(ServerLevel l,Object body,DeckSpot spot){
        if(spot==null || riders.values().stream().anyMatch(r->r.occupies(spot)))return false;
        Vec3 top=spot.top(body);
        return CampaignIntel.inWorld(top) && l.getEntities((net.minecraft.world.entity.Entity)null,DeckSpot.space(top),
            e->e instanceof DeckSeat || e instanceof ServerPlayer).isEmpty();
    }
    private DeckSpot available(ServerLevel l,Object body,FriendlySoldier soldier){
        for(int i=0;i<6;i++){
            DeckSpot spot=cabin.seat(l,body,i);
            if(waiting.containsValue(spot) || !free(l,body,spot))continue;
            if(AirLift.step(l,spot.top(body),spot.normal(body),soldier,false)!=null)return spot;
        }
        return null;
    }
    private void boardInfantry(ServerLevel l,Object body,ServerPlayer owner,long now){
        if(boardedAt<0){
            boardedAt=now;
            for(var soldier:RegionSquads.passengers(l,sortie.owner,selected,owner.position())){
                DeckSpot spot=available(l,body,soldier);
                if(spot==null)break;
                waiting.put(soldier.getUUID(),spot);
            }
            if(!waiting.isEmpty())message(l,"等候步兵登机 ×"+waiting.size());
        }
        if(now-boardedAt>=400 && !waiting.isEmpty()){
            message(l,waiting.size()+" 名步兵未赶到，留在原地");waiting.clear();
        }
        if((now-boardedAt)%4!=0)return;
        for(var it=waiting.entrySet().iterator();it.hasNext();){
            var e=it.next();
            if(!(l.getEntity(e.getKey()) instanceof FriendlySoldier soldier) ||
                !RegionSquads.eligibleForPickup(soldier,sortie.owner)){it.remove();continue;}
            DeckSpot spot=e.getValue();
            if(!spot.equals(cabin.seat(l,body,cabin.origin.getZ()-spot.base().getZ()-1)) || !free(l,body,spot)){
                spot=available(l,body,soldier);
                if(spot==null){it.remove();continue;}
                e.setValue(spot);
            }
            Vec3 step=AirLift.step(l,spot.top(body),spot.normal(body),soldier,false);
            if(step==null)continue;
            soldier.meetTransport(step,now+12);
            if(soldier.distanceToSqr(step)>2.25)continue;
            DeckSeat seat=DeckSeat.boardCabin(l,sortie.shipId,spot,soldier,step);
            if(seat!=null){riders.put(e.getKey(),seat);it.remove();}
        }
    }
    private void onGround(ServerLevel l,Object body,boolean inside,ServerPlayer owner,long now){
        if(!notified){
            notified=true;
            message(l,departed?"CH-53 已落稳，可自由下机":"CH-53 已落稳，从侧门走入机舱即可");
            if(departed)unloading=true;
        }
        if(ending){
            unloading=true;
            if(!cabin.inCabin(body,owner,false))departed=false;
            return;
        }
        if(unloading){
            if(!riders.isEmpty())return;
            unloading=false;
        }
        // A passenger who stayed on the deck at arrival must not trigger another lift.
        if(departed){
            if(cabin.inCabin(body,owner,false))outsideTicks=0;
            else if(++outsideTicks>=20){departed=false;resetBoarding();}
            return;
        }
        if(!inside){
            insideTicks=0;
            if(boardedAt>=0 && ++outsideTicks>=10){
                resetBoarding();unloading=!riders.isEmpty();
            }
            return;
        }
        outsideTicks=0;
        if(++insideTicks<10)return;
        boardInfantry(l,body,owner,now);
        if(!waiting.isEmpty() || riders.values().stream().anyMatch(seat->!seat.seated()))return;
        resetBoarding();departed=hover=true;
        pad=pad.add(new TacV(0,18,0));id++;
        message(l,"CH-53 起飞悬停 · 在区域指挥中点选下一处降落点");
    }
    public void close(ServerLevel l,HeliPilot p){
        window.begin();window.finish(l);
        riders.values().forEach(DeckSeat::release);
        riders.clear();p.occupied(false);p.assign(null);p.taxi=null;
    }
    public void tick(ServerLevel l,Object ship,HeliPilot p){
        long now=l.getGameTime();
        riders.entrySet().removeIf(e->!e.getValue().isAlive() || !e.getValue().isVehicle());
        if(cabin.origin==null){
            BlockPos flight=TaovAirFlightBridge.flightBlock(l,ship);
            if(flight==null)return;
            cabin.origin=flight.north(5);
        }
        Vec3 pos=VsPhysics.worldPos(ship);
        if(pos==null)return;
        ServerPlayer owner=l.getServer().getPlayerList().getPlayer(sortie.owner);
        if(owner!=null && owner.serverLevel()!=l)owner=null;
        boolean inside=cabin.inCabin(ship,owner,true);
        if(!ending && now>=sortie.untilTick-600){
            if(riders.isEmpty() && !departed && !inside){close(l,p);return;}
            ending=true;destination(pos.x,pos.z,now);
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
                pad=cabin.findPad(l,ship,goal,.55);search=now+10;
                if(pad!=null)id++;
            }
        }
        p.assign(new HeliOrder(id,pad==null?goal:pad,"接送",0,1,0,pad==null?Double.NaN:pad.y,26,now+35));
        boolean down=!hover && pad!=null && p.settled(id);
        if(down)onGround(l,ship,inside,owner,now);
        else if(pad==null && (now-started)%300==299)message(l,"CH-53 正在寻找平地，可重新指定落点");
        for(var seat:riders.values()){
            if(unloading && down || seat.descending())seat.release();else seat.renew();
        }
        p.occupied(inside || departed || !riders.isEmpty());
        if(ending && down && !p.carrying)close(l,p);
    }
    private void message(ServerLevel l,String text){
        var owner=l.getServer().getPlayerList().getPlayer(sortie.owner);
        if(owner!=null)owner.displayClientMessage(Component.literal(text),false);
    }
}
