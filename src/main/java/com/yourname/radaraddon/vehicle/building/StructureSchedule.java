package com.yourname.radaraddon.vehicle.building;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.TreeSet;
import static com.yourname.radaraddon.vehicle.building.StructureScan.*;

/** Single queue across dimensions. Each call to tick runs on the server thread. */
final class StructureSchedule {
    static final int CLUSTERS_PER_TICK=3, CELLS_PER_TICK=256, MAX_ACTIVE_ENTITIES=24;
    static final int MAX_DEPTH=10, READS_PER_TICK=4096, MAX_PENDING=4096, JOBS_PER_TICK=48;
    private final TreeSet<StructureJob> queue=new TreeSet<>();
    private final Map<StructureSite,Map<Long,StructureJob>> index=new IdentityHashMap<>();
    private long serial, last=Long.MIN_VALUE;

    int size() { return queue.size(); }

    void clear() {
        queue.clear();
        index.clear();
        last=Long.MIN_VALUE;
    }

    void unload(StructureSite site) {
        var seeds=index.remove(site);
        if (seeds!=null) seeds.values().forEach(queue::remove);
    }

    private void offer(StructureSite site, long seed, long hit, long due, int depth) {
        if (queue.size()>=MAX_PENDING) return;
        var seeds=index.computeIfAbsent(site,k->new HashMap<>());
        if (seeds.containsKey(seed)) return;
        StructureJob job=new StructureJob(site,seed,hit,due,serial++,depth);
        seeds.put(seed,job);
        queue.add(job);
    }

    void breach(StructureSite site, long pos, long now) {
        long due=now+2+Math.floorMod(Long.hashCode(pos),3);
        int x=x(pos), y=y(pos), z=z(pos);
        offer(site,key(x,y+1,z),pos,due,0);
        offer(site,key(x+1,y,z),pos,due,0);
        offer(site,key(x-1,y,z),pos,due,0);
        offer(site,key(x,y,z+1),pos,due,0);
        offer(site,key(x,y,z-1),pos,due,0);
    }

    void tick(long now, int active) {
        if (last==now) return;
        last=now;
        int reads=READS_PER_TICK, cells=CELLS_PER_TICK, left=CLUSTERS_PER_TICK;
        for (int n=0;n<JOBS_PER_TICK && !queue.isEmpty() && reads>0 && left>0 && cells>0;n++) {
            StructureJob j=queue.first();
            if (j.due>now || active>=MAX_ACTIVE_ENTITIES) return;
            if (j.scan==null) j.scan=new StructureScan(x(j.seed),y(j.seed),z(j.seed));
            if (!j.scan.step(j.site,reads)) return;
            reads-=j.scan.used();
            var clusters=j.scan.clusters();
            if (!clusters.isEmpty() && clusters.get(0).size()>cells) {
                j.scan=null; // Recheck the supports next tick before committing the entire cut.
                return;
            }
            queue.remove(j);
            var seeds=index.get(j.site);
            seeds.remove(j.seed);
            if (clusters.isEmpty()) continue;
            StructureCluster cut=clusters.get(0);
            cells-=cut.size();
            left--;
            if (!j.site.detach(cut,j.impact)) continue;
            if (cut.size()>=MIN_BLOCKS) active++;
            // A second breach in the same fragment must not trigger a duplicate wave.
            long[] positions=cut.blocks();
            for (long p:positions) {
                var duplicate=seeds.remove(p);
                if (duplicate!=null) queue.remove(duplicate);
                if (seeds.isEmpty()) break;
            }
            if (j.depth>=MAX_DEPTH) continue;
            long due=now+4+Math.floorMod(Long.hashCode(j.seed),3);
            for (long p:j.scan.continuation()) offer(j.site,p,j.impact,due,j.depth+1);
            var own=new HashSet<Long>();
            for (long p:positions) own.add(p);
            for (long p:own) {
                long up=key(x(p),y(p)+1,z(p));
                if (!own.contains(up)) offer(j.site,up,j.impact,due,j.depth+1);
            }
        }
    }
}
