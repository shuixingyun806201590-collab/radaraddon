package com.yourname.radaraddon.observer;

import java.util.*;

/** Bounded facts and real sensor state in one ServerLevel; no world references here. */
final class ReplayCombatJournal {
    // TAOV and the damage ledger can report one loss during adjacent server ticks.
    // A pooled ship ID can later identify a fresh hull, even in the same recording.
    private static final long LOSS_COALESCE_MS = 1000;
    private final Map<String,ReplayCombatEvent> locks=new LinkedHashMap<>();
    private final Map<String,Long> expiry=new HashMap<>();
    private final LinkedHashMap<String,Long> terminals=new LinkedHashMap<>();
    private final ReplayCombatEvent[] changes=new ReplayCombatEvent[2048];
    private long serial;
    private void add(ReplayCombatEvent event){changes[(int)(serial++%changes.length)]=event;}
    void lock(ReplayCombatEvent event,long deadline){
        String sensor=event.sensorKey();
        ReplayCombatEvent old=locks.get(sensor);
        if(old==null && locks.size()>=ReplayCombatBatch.MAX_LOCKS)return;
        if(old!=null&&(expiry.get(sensor)<event.timeMillis() || old.targetShip()!=event.targetShip() || old.sourceShip()!=event.sourceShip())){
            unlock(sensor,event.timeMillis());old=null;
        }
        locks.put(sensor,event);expiry.put(sensor,deadline);
        if(old==null)add(event);
    }
    void unlock(String key,long time){
        ReplayCombatEvent old=locks.remove(key);expiry.remove(key);
        if(old!=null)add(old.at(time,ReplayCombatEvent.UNLOCK));
    }
    void terminal(ReplayCombatEvent event){
        boolean loss = event.kind() == ReplayCombatEvent.DESTROYED;
        String key = event.kind() + "/" + event.targetShip() + "/" + (loss ? "" : event.munition());
        Long firstReport = terminals.get(key);
        if (firstReport != null) {
            if (!loss || event.timeMillis() - firstReport < LOSS_COALESCE_MS) return;
            terminals.remove(key);
        }
        terminals.put(key, event.timeMillis());
        if (terminals.size() > 2048) terminals.remove(terminals.keySet().iterator().next());
        add(event);
    }
    ReplayCombatBatch capture(long cursor,long now,double x,double y,double z,double range){
        for(Iterator<Map.Entry<String,Long>> it=expiry.entrySet().iterator();it.hasNext();){
            var e=it.next();if(e.getValue()>=now)continue;
            ReplayCombatEvent old=locks.remove(e.getKey());it.remove();add(old.at(now,ReplayCombatEvent.UNLOCK));
        }
        List<ReplayCombatEvent> held=new ArrayList<>(),recent=new ArrayList<>();
        for(ReplayCombatEvent lock:locks.values())if(visible(lock,x,y,z,range))held.add(lock);
        if(cursor>=0 && cursor<=serial){
            for(long i=serial;i>Math.max(cursor,serial-changes.length)&&recent.size()<ReplayCombatBatch.MAX_CHANGES;i--){
                ReplayCombatEvent e=changes[(int)((i-1)%changes.length)];
                if(visible(e,x,y,z,range))recent.add(e);
            }
            Collections.reverse(recent);
        }
        return new ReplayCombatBatch(serial,now,recent,held);
    }
    private static boolean visible(ReplayCombatEvent e,double x,double y,double z,double r){
        double tx=e.x()-x,ty=e.y()-y,tz=e.z()-z,sx=e.sourceX()-x,sy=e.sourceY()-y,sz=e.sourceZ()-z;
        return tx*tx+ty*ty+tz*tz<=r*r && sx*sx+sy*sy+sz*sz<=r*r;
    }
}
