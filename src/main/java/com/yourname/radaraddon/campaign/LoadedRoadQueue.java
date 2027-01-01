package com.yourname.radaraddon.campaign;

import it.unimi.dsi.fastutil.longs.Long2LongLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;

/** Single overworld, tick thread only. A watch and a load share the same scan.
 * Outstanding work never pins a chunk. A real edit bypasses the watch debounce. */
final class LoadedRoadQueue {
    static final int CAP=8192;
    static final long WATCH_QUIET=200;
    private final Long2ObjectLinkedOpenHashMap<LoadedRoadTask> work=new Long2ObjectLinkedOpenHashMap<>();
    private final Long2LongLinkedOpenHashMap sent=new Long2LongLinkedOpenHashMap();
    long dropped;

    void offer(long key, long now, boolean edited) {
        LoadedRoadTask task=work.get(key);
        if(task==null) {
            if(!edited && sent.getOrDefault(key,Long.MIN_VALUE)>now)return;
            if(work.size()>=CAP) {
                dropped++;
                if(!edited)return;
                work.removeFirst();
            }
            work.put(key,task=new LoadedRoadTask(key,now));
        }
        task.edited|=edited;
    }

    int size(){return work.size();}

    LoadedRoadTask rotate(){
        return work.isEmpty()?null:work.getAndMoveToLast(work.firstLongKey());
    }

    void finish(long key,long now,boolean published){
        work.remove(key);
        if(published){
            sent.putAndMoveToLast(key,now+WATCH_QUIET);
            if(sent.size()>CAP)sent.removeFirstLong();
        }
    }

    void unload(long key){work.remove(key);sent.remove(key);}
    void clear(){work.clear();sent.clear();dropped=0;}
}
