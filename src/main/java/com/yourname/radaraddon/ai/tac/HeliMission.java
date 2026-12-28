package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.logistics.SupplyBaseEndpoint;
import com.yourname.radaraddon.radionet.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Overrides are local to a sortie. A region's refreshed 35-tick lease cannot cancel them. */
final class HeliMission {
    static final int STATION=0, INBOUND=1, SERVICE=2, OUTBOUND=3, PARK=4;
    static final int DURATION=HeliRules.SERVICE_TICKS;
    int state;
    boolean hold;
    GaTarget focus;
    HeliOrder leg;
    UUID base,order;
    Vec3 origin;
    long finish;
    AirSupportSortie sortie;
    SupplyBaseEndpoint provider;
    boolean repair, park;
    java.util.Map<String,Integer> charged=java.util.Map.of();

    void fly(Vec3 at,boolean landing,String action) {
        leg=new HeliOrder(-100-state,TacSense.v(at),action,0,1,0,landing?at.y+7:Double.NaN,34,Long.MAX_VALUE);
    }
    void standby(Vec3 here){
        focus=null;state=STATION;finish=0;
        fly(here,false,"待命");
    }
    boolean start(ServerLevel l,HeliPilot p,AirSupportSortie s){
        return start(l,p,s,null);
    }
    boolean start(ServerLevel l,HeliPilot p,AirSupportSortie s,UUID destination){
        if(state!=STATION || p.body==null || !AirSupportOps.clearOfCrew(l,s))return false;
        provider=SupplyBaseEndpoint.current();
        origin=p.location();
        sortie=s;
        park=destination!=null;
        if(park && provider==null)return false;
        base=park?destination:provider==null?null:provider.nearest(l,s.owner,p.shipId,origin);
        Vec3 pad=pad(l);
        if(pad==null)return false;
        order=UUID.randomUUID();focus=null;
        state=INBOUND;fly(pad,true,"返航");
        return true;
    }
    Vec3 pad(ServerLevel l){
        if(provider==null)return sortie.exit;
        return base==null || provider!=SupplyBaseEndpoint.current()?null:provider.pad(l,sortie.owner,base);
    }
    void tick(ServerLevel l,HeliPilot p,boolean arrived,long now){
        if(state==OUTBOUND && arrived){standby(origin);return;}
        if(state!=SERVICE && state!=INBOUND)return;
        Vec3 pad=pad(l);
        if(pad==null || sortie.shipId!=p.shipId){
            sortie.rebuildAt=null;
            standby(p.location());return;
        }
        if(leg.point().sub(TacSense.v(pad)).len()>.5)fly(pad,true,"返航");
        if(!arrived || p.location().distanceToSqr(pad.add(0,7,0))>9){
            if(state==SERVICE)finish=now+DURATION;
            return;
        }
        if(state==INBOUND){
            p.stores.verify(p.shipId);
            if(!AirSupportOps.clearOfCrew(l,sortie))return;
            repair=p.stores.damaged(VsPhysics.shipById(l,p.shipId));
            if(provider!=null && !provider.begin(l,sortie.owner,base,p.shipId,order,p.stores.cost(),repair)){
                standby(p.location());
                var player=l.getServer().getPlayerList().getPlayer(sortie.owner);
                if(player!=null)player.displayClientMessage(net.minecraft.network.chat.Component.literal("补给点不可用或库存不足，武直原地待命"),true);
                return;
            }
            charged=p.stores.cost();
            state=SERVICE;finish=now+DURATION;
        }
        if(now<finish || !AirSupportOps.clearOfCrew(l,sortie))return;
        if(repair){sortie.rebuildPark=park;sortie.rebuildAt=park?pad:origin;sortie.rebuildHold=hold;return;}
        p.stores.reload(p.shipId);
        if(park){state=PARK;finish=0;}else resume(origin,hold);
    }
    void resume(Vec3 at,boolean held){
        state=OUTBOUND;origin=at;finish=0;hold=held;
        fly(at,false,"返回战区");
    }
}
