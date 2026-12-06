package com.yourname.radaraddon.vs2;

import java.util.concurrent.atomic.AtomicInteger;
import org.valkyrienskies.core.apigame.world.chunks.BlockType;
import org.valkyrienskies.core.apigame.world.chunks.TerrainUpdate;

/** Bounded background assembly. No world reads, waits, terrain submission, or shared builders. */
public final class VsAheadPreparation {
    // Each native dense update owns 4096 ints: at most 2 MiB of queued voxel payload per world.
    public static final int MAX_SECTIONS=128;
    private final AtomicInteger reserved=new AtomicInteger();
    private final VsAheadBuilderFactory factory;
    private final BlockType air, solid, water, lava;
    private volatile boolean enabled=true;
    public VsAheadPreparation(VsAheadBuilderFactory factory, BlockType air, BlockType solid, BlockType water, BlockType lava) {
        this.factory=factory; this.air=air; this.solid=solid; this.water=water; this.lava=lava;
    }
    public int reservedSections() { return reserved.get(); }
    void release(int count) { reserved.addAndGet(-count); }
    private boolean reserve(int count) {
        for(int current=reserved.get(); current+count<=MAX_SECTIONS; current=reserved.get())
            if(reserved.compareAndSet(current,current+count)) return true;
        return false;
    }
    public void prepare(VsAheadColumn column) {
        if(!enabled || column.failed || column.prepared!=null) return;
        int count=0;
        for(int i=0;i<column.dense.length && column.low+i<column.firstEmpty;i++) {
            byte[] kinds=column.dense[i];
            if(kinds!=null && !(kinds.length==1 && kinds[0]==VsAheadColumn.AIR)) count++;
        }
        // Capacity pressure falls back to the existing server path; never wait on the workers.
        if(count==0 || !reserve(count)) return;
        boolean published=false;
        long started=System.nanoTime();
        try {
            TerrainUpdate[] updates=new TerrainUpdate[column.dense.length];
            int[] highest=new int[column.dense.length];
            java.util.Arrays.fill(highest,Integer.MIN_VALUE);
            for(int i=0;i<updates.length && column.low+i<column.firstEmpty;i++) {
                byte[] kinds=column.dense[i];
                if(kinds==null || kinds.length==1 && kinds[0]==VsAheadColumn.AIR) continue;
                if(kinds.length!=1 && kinds.length!=4096) throw new IllegalArgumentException("invalid terrain section length");
                TerrainUpdate.Builder builder=factory.create(column.cx,column.low+i,column.cz);
                int last=-1;
                for(int y=0;y<16;y++) for(int z=0;z<16;z++) for(int x=0;x<16;x++) {
                    byte kind=kinds.length==1?kinds[0]:kinds[x+16*z+256*y];
                    builder.addBlock(x,y,z,kind==VsAheadColumn.SOLID?solid:kind==VsAheadColumn.WATER?water:kind==VsAheadColumn.LAVA?lava:air);
                    if(kind!=VsAheadColumn.AIR) last=y;
                }
                updates[i]=builder.build();
                if(last>=0) highest[i]=((column.low+i)<<4)+last;
            }
            column.prepared=new VsAheadPrepared(updates,highest,this,count);
            column.prepareNs=System.nanoTime()-started;
            published=true;
        } catch(RuntimeException | LinkageError failure) {
            enabled=false;
            throw failure; // Caller logs and publishes the unchanged raw column for the original path.
        } finally {
            if(!published) release(count);
        }
    }
}
