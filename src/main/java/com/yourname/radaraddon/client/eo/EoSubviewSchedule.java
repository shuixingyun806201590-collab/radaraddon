package com.yourname.radaraddon.client.eo;

import java.util.*;

/** One additional world render globally. Background views stay at five Hz; the central flight seeker may use 20 Hz. */
public final class EoSubviewSchedule {
    private final Map<String,EoSubviewRequest> requests=new LinkedHashMap<>();
    private long lastGrant=Long.MIN_VALUE,interval=200_000_000L;
    private long lastDuration;
    private boolean rendering;
    public long granted, deferred, totalNanos;
    public boolean claim(String id,int priority,long now){
        return claim(id,priority,now,false);
    }
    public boolean claim(String id,int priority,long now,boolean focused){
        requests.values().removeIf(r->now<r.requested||now-r.requested>250_000_000L);
        if(requests.size()>=64&&!requests.containsKey(id)){deferred++;return false;}
        EoSubviewRequest r=requests.computeIfAbsent(id,k->new EoSubviewRequest());r.requested=now;r.priority=priority;
        long wait=focused?focusedInterval(lastDuration):interval;
        if(rendering || lastGrant!=Long.MIN_VALUE && now-lastGrant<wait){deferred++;return false;}
        String first=null;EoSubviewRequest best=null;
        for(var entry:requests.entrySet()){
            var c=entry.getValue();
            if(best==null||c.served<best.served||c.served==best.served&&c.priority>best.priority){first=entry.getKey();best=c;}
        }
        if(!id.equals(first)){deferred++;return false;}
        r.served=now;lastGrant=now;rendering=true;granted++;return true;
    }
    public void finish(long duration){
        rendering=false;duration=Math.max(0,duration);totalNanos+=duration;
        lastDuration=duration;
        // Preserve the previous texture under expensive shaders; never affect gameplay timing.
        interval=duration>33_333_333L?Math.min(1_000_000_000L,Math.max(200_000_000L,duration*10)):200_000_000L;
    }
    /** Four times the previous render cost limits its estimated duty cycle to 25%, without a slow-render cap. */
    private static long focusedInterval(long duration){
        return Math.max(50_000_000L,duration>Long.MAX_VALUE/4?Long.MAX_VALUE:duration*4);
    }
    public void reset(){requests.clear();lastGrant=Long.MIN_VALUE;rendering=false;interval=200_000_000L;lastDuration=0;}
}
