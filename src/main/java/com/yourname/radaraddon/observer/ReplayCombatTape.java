package com.yourname.radaraddon.observer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Per recording/segment, collapses lock heartbeats and opens locks that predate recording. */
public final class ReplayCombatTape {
    private final List<ReplayCombatEvent> events=new ArrayList<>();
    private final Map<String,ReplayCombatEvent> held=new LinkedHashMap<>();
    private long lastCursor=-1,lastServerMillis=-1;
    public List<ReplayCombatEvent> events(){return List.copyOf(events);}
    public int size(){return events.size();}
    public boolean full(){return events.size()>=ReplayCombatEvent.MAX_EVENTS-2*ReplayCombatBatch.MAX_CHANGES-3*ReplayCombatBatch.MAX_LOCKS;}
    public long end(){return events.isEmpty()?0:events.get(events.size()-1).timeMillis();}
    public void clear(){events.clear();held.clear();lastCursor=-1;lastServerMillis=-1;}

    public void sample(ReplayCombatBatch batch,long clipMillis) {
        if(batch==null || full() || batch.cursor()<lastCursor || batch.serverMillis()<lastServerMillis)return;
        long now=Math.max(end(),clipMillis);
        if(batch.cursor()>lastCursor)for(ReplayCombatEvent change:batch.changes()) {
            long time=clipMillis-(batch.serverMillis()-change.timeMillis());
            if(time<0)continue;
            transition(change,Math.max(end(),Math.min(now,time)));
        }
        lastCursor=batch.cursor();lastServerMillis=batch.serverMillis();
        Set<String> retained=new HashSet<>();
        for(ReplayCombatEvent lock:batch.locks()){
            retained.add(lock.sensorKey());transition(lock,now);
        }
        for(ReplayCombatEvent previous:List.copyOf(held.values()))
            if(!retained.contains(previous.sensorKey()))transition(previous.at(now,ReplayCombatEvent.UNLOCK),now);
    }
    private void transition(ReplayCombatEvent event,long time){
        if(event.kind()==ReplayCombatEvent.LOCK){
            ReplayCombatEvent previous=held.put(event.sensorKey(),event);
            if(previous!=null && previous.targetShip()==event.targetShip() && previous.sourceShip()==event.sourceShip())return;
            if(previous!=null)events.add(previous.at(time,ReplayCombatEvent.UNLOCK));
        }else if(event.kind()==ReplayCombatEvent.UNLOCK){
            ReplayCombatEvent previous=held.get(event.sensorKey());
            if(previous==null || previous.targetShip()!=event.targetShip())return;
            held.remove(event.sensorKey());
        }
        events.add(event.at(time,event.kind()));
    }
}
