package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Player-selected ground transport. Unlike rapid movement, has no automatic destination. */
final class RadioRide {
    private final FriendlyTank tank;
    private final Map<UUID,FriendlySoldier> waiting=new LinkedHashMap<>();
    private final Map<UUID,DeckSpot> places=new LinkedHashMap<>();
    private final Map<UUID,DeckSeat> aboard=new LinkedHashMap<>();
    private final Set<DeckSeat> leaving=new HashSet<>();
    private long deadline;
    private boolean loading,assigned;
    RadioRide(FriendlyTank tank){this.tank=tank;}
    boolean busy(){return loading || !leaving.isEmpty();}
    boolean empty(){return !busy() && aboard.isEmpty();}
    String status(){return !leaving.isEmpty()?"下车中":loading?"登车中 "+aboard.size()+" / "+(aboard.size()+waiting.size()):"搭载 "+aboard.size()+" 人";}
    boolean contains(UUID id){return waiting.containsKey(id) || aboard.containsKey(id);}
    void board(List<FriendlySoldier> people){
        long now=tank.level.getGameTime();
        loading=true;assigned=false;deadline=now+1200;
        for(var s:people){
            waiting.put(s.getUUID(),s);
            s.meetTransport(s.position(),now+12);
        }
        tank.routed=null;FriendlyArmor.stop(tank);
    }
    void unload(Set<String> groups){
        waiting.values().removeIf(s->groups.contains("F"+s.squad()));
        places.keySet().retainAll(waiting.keySet());
        aboard.entrySet().removeIf(e->{
            DeckSeat seat=e.getValue();
            if(!(seat.getFirstPassenger() instanceof FriendlySoldier s) || !groups.contains("F"+s.squad()))return false;
            leaving.add(seat);return true;
        });
        if(!leaving.isEmpty())FriendlyArmor.stop(tank);
    }
    void tick(){
        var level=tank.level;
        long now=level.getGameTime();
        aboard.entrySet().removeIf(e->!e.getValue().isAlive() || !e.getValue().isVehicle() || e.getValue().descending());
        leaving.removeIf(s->!s.isAlive() || !s.isVehicle());
        Object body=VsPhysics.loadedShipById(level,tank.ship);
        if(body==null || !tank.mode.equals("auto") || !(level.getPlayerByUUID(tank.owner) instanceof net.minecraft.server.level.ServerPlayer player)
                || !player.isAlive() || !tank.team.equals(com.yourname.radaraddon.compat.taov.TaovFactionBridge.teamKey(player))){
            waiting.clear();places.clear();loading=false;
            leaving.addAll(aboard.values());aboard.clear();
            for(var seat:leaving)seat.release();
            return;
        }
        aboard.values().forEach(DeckSeat::renew);
        if(!busy())return;
        FriendlyArmor.stop(tank);
        boolean stopped=VsPhysics.linearVelocity(body).length()<.65;
        for(var seat:leaving)if(stopped)seat.release();else seat.renew();
        if(!loading)return;
        waiting.values().removeIf(s->!RegionSquads.eligibleForPickup(s,tank.owner));
        if(now>=deadline)waiting.clear();
        if(!stopped && !waiting.isEmpty())return;
        if(!assigned){
            var here=VsPhysics.worldPos(body);
            if(!CampaignIntel.inWorld(here))return;
            var people=waiting.values().stream().sorted(Comparator.comparingDouble(s->s.distanceToSqr(here))).toList();
            int i=0;
            for(DeckSpot spot:DeckSpot.find(tank,body)){
                if(i>=people.size())break;
                if(DeckSpot.ground(level,spot.top(body),spot.normal(body),people.get(i),false)!=null)
                    places.put(people.get(i++).getUUID(),spot);
            }
            waiting.keySet().retainAll(places.keySet());
            assigned=true;
        }
        for(var it=waiting.values().iterator();it.hasNext();){
            FriendlySoldier s=it.next();
            DeckSpot spot=places.get(s.getUUID());
            Vec3 top=spot.top(body);
            if(!CampaignIntel.inWorld(top)){it.remove();continue;}
            Vec3 step=DeckSpot.ground(level,top,spot.normal(body),s,false);
            if(step==null){it.remove();continue;}
            s.meetTransport(step,now+12);
            if(s.distanceToSqr(step)>2.25 || !spot.clear(level,body,s))continue;
            DeckSeat seat=DeckSeat.mount(level,tank.ship,spot,s,step);
            if(seat!=null){aboard.put(s.getUUID(),seat);it.remove();}
        }
        if(!waiting.isEmpty() || aboard.values().stream().anyMatch(s->!s.seated()))return;
        loading=false;places.clear();
        int split=FriendGroup.splitPassengers(level,tank.owner,aboard.keySet());
        player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                (aboard.isEmpty()?"无可用座位或未赶到":status())+(split>0?" · 未登车成员已另编小队":"")),true);
        RegionOrders.get(level).urgent=true;
    }
}
