package com.yourname.radaraddon.client.observer.replay;

import com.yourname.radaraddon.observer.ReplayCombatEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Playback-clock state. Seeking backwards reconstructs the lock state at that exact time. */
public final class ReplayBattleTimeline {
    public static final long HIT_MS=1500, LOSS_MS=3400;
    private static final int DRAW_EFFECTS=32;
    private final List<ReplayCombatEvent> events;
    private final Map<String,ReplayCombatEvent> locks=new LinkedHashMap<>();
    private final List<ReplayCombatEvent> effects=new ArrayList<>();
    private int next;
    private long time=-1;
    private byte[] ticks=new byte[0];

    public ReplayBattleTimeline(List<ReplayCombatEvent> events){this.events=List.copyOf(events);}
    public void seek(long now) {
        if(now==time)return;
        if(now<time){locks.clear();next=0;}
        time=now;
        while(next<events.size()&&events.get(next).timeMillis()<=time){
            ReplayCombatEvent e=events.get(next++);
            if(e.kind()==ReplayCombatEvent.LOCK)locks.put(e.sensorKey(),e);
            if(e.kind()==ReplayCombatEvent.UNLOCK){
                var held=locks.get(e.sensorKey());
                if(held!=null&&held.targetShip()==e.targetShip())locks.remove(e.sensorKey());
            }
        }
        effects.clear();
        boolean includedLoss=false;
        for(int i=next-1;i>=0;i--){
            ReplayCombatEvent e=events.get(i);
            long age=now-e.timeMillis();
            if(age>=LOSS_MS)break;
            boolean loss=e.kind()==ReplayCombatEvent.DESTROYED;
            if(loss||e.kind()==ReplayCombatEvent.HIT&&age<HIT_MS){
                if(effects.size()<DRAW_EFFECTS)effects.add(e);
                else if(loss&&!includedLoss)effects.set(DRAW_EFFECTS-1,e);
                includedLoss|=loss;
            }
            if(effects.size()==DRAW_EFFECTS&&includedLoss)break;
        }
    }
    public Collection<ReplayCombatEvent> locks(){return locks.values();}
    public List<ReplayCombatEvent> effects(){return effects;}
    public ReplayCombatEvent headline(){
        for(var e:effects)if(e.kind()==ReplayCombatEvent.DESTROYED)return e;
        return effects.isEmpty()?null:effects.get(0);
    }
    /** One mark per pixel; confirmed loss takes precedence over a coincident hit. */
    public byte[] marks(int width,long duration){
        if(width<=0)return new byte[0];
        if(ticks.length!=width){
            ticks=new byte[width];
            for(var e:events){
                if(e.kind()!=ReplayCombatEvent.HIT&&e.kind()!=ReplayCombatEvent.DESTROYED)continue;
                int index=(int)Math.min(width-1,e.timeMillis()*(width-1)/Math.max(1,duration));
                ticks[index]=(byte)Math.max(ticks[index],e.kind());
            }
        }
        return ticks;
    }
}
