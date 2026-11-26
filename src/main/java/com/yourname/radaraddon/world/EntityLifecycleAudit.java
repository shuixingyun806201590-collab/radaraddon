package com.yourname.radaraddon.world;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.UUID;

/** Bounded, observational lifecycle accounting. Not an authoritative entity registry.
 * All access belongs to the level's server thread; no world or entity is retained strongly.
 */
public final class EntityLifecycleAudit<T> {
    private final int limit;
    private final HashMap<UUID, WeakReference<T>> seen = new HashMap<>();
    private long joins, leaves, repeated, overlap, staleLeaves, unknownLeaves, capacityDrops, nonfinite;
    private int peak;
    public EntityLifecycleAudit(int limit) {
        if (limit < 1) throw new IllegalArgumentException("limit");
        this.limit=limit;
    }
    public void join(UUID id, T instance, boolean finite) {
        joins++;
        if (!finite) nonfinite++;
        WeakReference<T> previous=seen.get(id);
        if(previous!=null) {
            T old=previous.get();
            if(old==instance) { repeated++; return; }
            if(old!=null) overlap++;
        } else if(seen.size()>=limit) {
            capacityDrops++;
            return;
        }
        seen.put(id,new WeakReference<>(instance));
        peak=Math.max(peak,seen.size());
    }
    public void leave(UUID id,T instance) {
        leaves++;
        WeakReference<T> previous=seen.get(id);
        if(previous==null) { unknownLeaves++; return; }
        T old=previous.get();
        if(old!=null && old!=instance) { staleLeaves++; return; }
        seen.remove(id);
    }
    public int pruneCollected() {
        int before=seen.size();
        seen.values().removeIf(r->r.get()==null);
        return before-seen.size();
    }
    public long[] snapshot() {
        return new long[]{joins,leaves,repeated,overlap,staleLeaves,unknownLeaves,capacityDrops,nonfinite,seen.size(),peak};
    }
    public String report() {
        return "join events="+joins+", leave events="+leaves+", repeated join="+repeated+
            ", UUID overlap observations="+overlap+", older-instance leaves="+staleLeaves+
            ", unobserved leaves="+unknownLeaves+", capacity skips="+capacityDrops+
            ", nonfinite joins="+nonfinite+", tracked="+seen.size()+"/"+limit+", peak="+peak+
            " (events, not confirmed duplicate live entities)";
    }
}
