package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.ai.tac.*;
import com.yourname.radaraddon.campaign.soldier.*;
import net.minecraft.server.level.ServerLevel;
import java.util.*;
import java.util.function.Predicate;

/** Orders are leased on publish, never on roster scan. Support recalls take priority. */
final class RegionFlights {
    private final Map<Long,AirLift> lifts=new HashMap<>();
    private final Map<Long,HeliPilot> leased=new HashMap<>();
    private final MarchWindow window=new MarchWindow();
    private final Set<Long> used=new HashSet<>();
    final Set<UUID> reserved=new HashSet<>();
    private static long id(RegionTask t){return t.id.getLeastSignificantBits()^((long)t.stage<<32)^t.order;}
    void begin(){window.begin();reserved.clear();used.clear();}
    void status(RegionTask t,Map<String,Participant> pool,RegionAir air){
        t.flightState.clear();t.settled.clear();
        for(String key:t.active.keySet()){
            Participant p=pool.get(key);
            if(p==null || p.type()!=Participant.HELI)continue;
            long sid=air.hull(key);
            HeliPilot pilot=HeliDriver.pilot(sid);
            if(pilot==null)continue;
            AirLift lift=lifts.get(sid);
            String state=pilot.navigation();
            boolean busy=lift!=null && lift.busy();
            if(busy)state=lift.state()+" "+state;
            t.flightState.put(key,state.isEmpty()?"接令":state);
            if(!busy && pilot.settled(id(t))){
                t.settled.add(key);
                if(state.isEmpty())t.flightState.put(key,"到位");
            }
        }
    }
    void issue(ServerLevel l,RegionTask t,Map<String,Participant> pool,RegionAir air,Predicate<Participant> ok){
        List<Participant> group=t.active.keySet().stream().map(pool::get).filter(Objects::nonNull)
            .filter(ok).sorted(Comparator.comparing(Participant::key)).toList();
        List<Participant> wing=group.stream().filter(p->p.type()==Participant.HELI && HeliDriver.pilot(air.hull(p.key()))!=null).toList();
        if(wing.isEmpty())return;
        long now=l.getGameTime();
        TacV goal=new TacV(t.goal.x()+.5,0,t.goal.z()+.5);
        if(Double.isNaN(t.flightBearing))t.flightBearing=Math.atan2(goal.x-wing.get(0).x(),goal.z-wing.get(0).z());
        Participant leader=group.stream().filter(p->p.type()==Participant.VEHICLE).findFirst().orElse(null);
        for(int slot=0;slot<wing.size();slot++){
            Participant p=wing.get(slot);
            long sid=air.hull(p.key());
            HeliPilot pilot=HeliDriver.pilot(sid);
            if(pilot==null || pilot.taxi!=null || !used.add(sid))continue;
            if(leased.get(sid)!=pilot)lifts.remove(sid);
            TacV at=new TacV(p.x(),0,p.z());
            boolean follow=!pilot.transport() && t.order==RegionTask.ADVANCE && leader!=null &&
                t.goal.distance(leader.x(),leader.z())>110;
            TacV dest=follow?new TacV(leader.x(),0,leader.z()):goal;
            String mode=follow?"跟随":switch(t.order){case RegionTask.GATHER->"集结";case RegionTask.RETURN->"撤回";
                case RegionTask.HOLD->"驻留";default->"转移";};
            HeliOrder order=new HeliOrder(id(t),dest,mode,slot,wing.size(),t.flightBearing,Double.NaN,32,now+35);
            // Radio movement never implicitly loads troops. Only the campaign uses automatic lifts.
            if(pilot.transport() && t.leader==null){
                AirLift lift=lifts.computeIfAbsent(sid,AirLift::new);
                order=lift.update(l,pilot,order,at,group,reserved,false);
            }
            publish(l,sid,pilot,at,order);
        }
    }
    private void publish(ServerLevel l,long sid,HeliPilot pilot,TacV pos,HeliOrder order){
        pilot.assign(order);leased.put(sid,pilot);
        preload(l,pos,order);
    }
    private void preload(ServerLevel l,TacV pos,HeliOrder order){
        TacV delta=order.destination(false).sub(pos).flat();
        for(int step=0;step<=96;step+=32){
            TacV point=pos.add(delta.unit().scale(Math.min(step,delta.len())));
            window.request(l,point.x,point.z);
            if(step>=delta.len())break;
        }
    }
    void finish(ServerLevel l){
        for(var it=leased.entrySet().iterator();it.hasNext();){
            var e=it.next();long sid=e.getKey();
            if(used.contains(sid))continue;
            HeliPilot pilot=e.getValue();
            AirLift lift=lifts.get(sid);
            if(pilot.taxi!=null){it.remove();lifts.remove(sid);continue;}
            if(lift!=null && pilot.carrying && HeliDriver.pilot(sid)==pilot){
                var pos=com.yourname.radaraddon.vs2.VsPhysics.worldPos(com.yourname.radaraddon.vs2.VsPhysics.loadedShipById(l,sid));
                if(pos!=null){
                    TacV here=new TacV(pos.x,0,pos.z);
                    HeliOrder stop=new HeliOrder(-4,here,"取消卸客",0,1,0,Double.NaN,15,l.getGameTime()+35);
                    HeliOrder order=lift.update(l,pilot,stop,here,List.of(),reserved,true);
                    pilot.assign(order);
                    preload(l,here,order);
                    continue;
                }
            }
            pilot.assign(null);it.remove();lifts.remove(sid);
        }
        window.finish(l);
    }
}
