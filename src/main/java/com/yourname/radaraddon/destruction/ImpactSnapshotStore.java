package com.yourname.radaraddon.destruction;

import java.util.Map;

/** Keyed snapshot holder; taking one removes it, a stale one reads as absent. Pure, tested directly. */
public final class ImpactSnapshotStore<K> {
    private final Map<K,ImpactSnapshot> map;

    public ImpactSnapshotStore(Map<K,ImpactSnapshot> backing){
        this.map=backing;
    }
    public void put(K key,ImpactSnapshot snapshot){
        if(key!=null&&snapshot!=null)map.put(key,snapshot);
    }
    /** Removes the key's snapshot; null when there is none or it is older than {@link ImpactSnapshot#MAX_AGE}. */
    public ImpactSnapshot take(K key,long now){
        if(key==null)return null;
        ImpactSnapshot s=map.remove(key);
        return s!=null&&s.freshAt(now)?s:null;
    }
    /** Same freshness rule as {@link #take}, but the entry stays. */
    public ImpactSnapshot peek(K key,long now){
        if(key==null)return null;
        ImpactSnapshot s=map.get(key);
        return s!=null&&s.freshAt(now)?s:null;
    }
    public void clear(){
        map.clear();
    }
    public int size(){
        return map.size();
    }
}
