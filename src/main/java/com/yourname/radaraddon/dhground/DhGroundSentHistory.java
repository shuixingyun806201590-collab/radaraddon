package com.yourname.radaraddon.dhground;

import java.util.LinkedHashSet;

/** Server-thread-only insertion-order history. Snapshot is borrowed, not mutable by callers. */
final class DhGroundSentHistory {
    private final int limit;
    private final LinkedHashSet<Long> keys=new LinkedHashSet<>();
    private long[] scratch=new long[0];
    private boolean dirty=true;
    DhGroundSentHistory(int limit) {
        if(limit<=0) throw new IllegalArgumentException("limit");
        this.limit=limit;
    }
    int size() { return keys.size(); }
    void sent(long key) {
        keys.remove(key);
        keys.add(key);
        if(keys.size()>limit) {
            var it=keys.iterator();
            it.next();
            it.remove();
        }
        dirty=true;
    }
    long[] snapshot() {
        if(!dirty) return scratch;
        int size=keys.size();
        if(scratch.length<size) scratch=new long[Math.min(limit,Math.max(size,Math.max(16,scratch.length*2)))];
        int i=0;
        for(long key:keys) scratch[i++]=key;
        dirty=false;
        return scratch;
    }
}
