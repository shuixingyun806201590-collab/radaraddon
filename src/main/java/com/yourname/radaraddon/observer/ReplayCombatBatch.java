package com.yourname.radaraddon.observer;

import java.util.List;

/** Changes since one recorder's cursor plus the actual currently held lock per sensor. */
public record ReplayCombatBatch(long cursor, long serverMillis, List<ReplayCombatEvent> changes, List<ReplayCombatEvent> locks) {
    public static final int MAX_CHANGES=256, MAX_LOCKS=128;
    public ReplayCombatBatch {
        if(cursor<0 || serverMillis<0 || changes.size()>MAX_CHANGES || locks.size()>MAX_LOCKS)
            throw new IllegalArgumentException("invalid combat batch");
        changes=List.copyOf(changes);locks=List.copyOf(locks);
        for(ReplayCombatEvent event:changes)if(event.timeMillis()>serverMillis)throw new IllegalArgumentException("future event");
        var sources=new java.util.HashSet<String>();
        for(ReplayCombatEvent lock:locks)if(lock.kind()!=ReplayCombatEvent.LOCK || lock.timeMillis()>serverMillis || !sources.add(lock.sensorKey()))
            throw new IllegalArgumentException("invalid held lock");
    }
}
