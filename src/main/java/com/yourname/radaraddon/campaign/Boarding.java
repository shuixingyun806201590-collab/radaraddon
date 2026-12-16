package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** A single boarding opportunity per trip. Seats in use are renewed only while both orders agree. */
final class Boarding {
    private final FriendlyTank tank;
    private final Map<UUID,DeckSpot> queue=new LinkedHashMap<>();
    private final Map<UUID,DeckSeat> riding=new HashMap<>();
    private RegionGoal goal;
    private long start;
    private double dropAt=-1;
    boolean occupied(){return !queue.isEmpty() || !riding.isEmpty();}
    private long stoppedSince=-1,rollUntil;
    private boolean assigned,unloading;

    Boarding(FriendlyTank tank,RegionGoal goal,long now){this.tank=tank;this.goal=goal;start=now;}
    void cancel(){queue.clear();riding.values().forEach(DeckSeat::release);}
    String update(RegionGoal target,double distance,List<FriendlySoldier> squad,Set<UUID> reserved){
        long now=tank.level.getGameTime();
        Object body=VsPhysics.loadedShipById(tank.level,tank.ship);
        if(body==null){cancel();return null;}
        Map<UUID,FriendlySoldier> people=new HashMap<>();
        for(FriendlySoldier s:squad)if(!reserved.contains(s.getUUID()))people.put(s.getUUID(),s);
        riding.entrySet().removeIf(e->{
            if(!e.getValue().isAlive() || !e.getValue().isVehicle())return true;
            if(!people.containsKey(e.getKey()))e.getValue().release();
            else e.getValue().renew();
            return false;
        });

        if(!goal.equals(target)){
            goal=target;start=now;assigned=!riding.isEmpty();unloading=false;queue.clear();dropAt=-1;
        }
        boolean stopped=VsPhysics.linearVelocity(body).length()<.65;
        if(dropAt<0)dropAt=MarchPath.dropRange(goal,distance);
        if(distance<=dropAt || unloading){
            unloading=true;queue.clear();
            if(riding.isEmpty())return null;
            if(now<rollUntil && distance>20)return null;
            if(stopped){
                if(stoppedSince<0)stoppedSince=now;
                // No dry landing on this part of a bridge. Move a little, then check again.
                if(now-stoppedSince>=80 && distance>20 && riding.values().stream().noneMatch(DeckSeat::descending)){
                    rollUntil=now+60;stoppedSince=-1;
                    return null;
                }
                cancel();
            }else stoppedSince=-1;
            return stopped?"正在下车":"停车下客";
        }
        if(now-start>=MarchPath.WAIT || !assigned && !MarchPath.pickup(goal,distance,now-start)){queue.clear();assigned=true;}
        if(!assigned){
            Vec3 here=VsPhysics.worldPos(body);
            var nearby=people.values().stream().filter(s->!s.isPassenger() && s.distanceToSqr(here)<=48*48)
                .sorted(Comparator.comparingDouble(s->s.distanceToSqr(here))).toList();
            if(!nearby.isEmpty() && !stopped)return "停车接人";
            assigned=true;
            if(!nearby.isEmpty()){
                var seats=DeckSpot.find(tank,body);
                int n=0,limit=MarchPath.capacity(nearby.size(),seats.size());
                for(DeckSpot spot:seats){
                    if(n==limit)break;
                    if(DeckSpot.ground(tank.level,spot.top(body),spot.normal(body),nearby.get(n),false)!=null)
                        queue.put(nearby.get(n++).getUUID(),spot);
                }
            }
        }
        for(var it=queue.entrySet().iterator();it.hasNext();){
            var e=it.next();
            FriendlySoldier s=people.get(e.getKey());
            if(s==null || s.isPassenger()){it.remove();continue;}
            DeckSpot spot=e.getValue();
            Vec3 top=spot.top(body);
            if(!CampaignIntel.inWorld(top)){it.remove();continue;}
            Vec3 at=DeckSpot.ground(tank.level,top,spot.normal(body),s,false);
            if(at==null){it.remove();continue;}
            reserved.add(s.getUUID());
            s.march(at,now+10,true);
            if(!stopped || s.distanceToSqr(at)>2.25 || !spot.clear(tank.level,body,s))continue;
            DeckSeat seat=DeckSeat.mount(tank.level,tank.ship,spot,s,at);
            if(seat!=null)riding.put(s.getUUID(),seat);
            it.remove();
        }
        return !queue.isEmpty() || riding.values().stream().anyMatch(s->!s.seated())?"等候上车 "+riding.size()+"/"+(queue.size()+riding.size()):null;
    }
}
