package com.yourname.radaraddon.world;

import com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.function.IntBinaryOperator;

/** Retains unresolved flight segments while asynchronous height samples arrive. Never waits on chunk I/O.
 * Bounded to 16 segments / 40 ticks per round; expiry is counted, not silently claimed as a checked miss. */
final class ChunkFreeGroundContact implements IntBinaryOperator {
    private final ServerLevel level;
    private final ChunkFreeGroundSweep sweep=new ChunkFreeGroundSweep();
    private final double[][] pending=new double[16][6];
    private final long[] times=new long[16];
    private int count;
    long expired;
    ChunkFreeGroundContact(ServerLevel level){this.level=level;}
    boolean pending(){return count>0;}

    Vec3 check(Vec3 from,Vec3 to,long tick) {
        for(int i=0;i<count;) {
            double[] p=pending[i];
            if(sweep.sweep(p[0],p[1],p[2],p[3],p[4],p[5],this)) return hit();
            if(!sweep.missing || tick-times[i]>40) {
                if(sweep.missing) expired++;
                remove(i);
            } else i++;
        }
        // Finish old low-altitude segments above, but do not enqueue impossible high-sky contacts.
        if (Double.isFinite(from.y) && Double.isFinite(to.y)
                && Math.min(from.y,to.y)>level.getMaxBuildHeight()) return null;
        if(sweep.sweep(from.x,from.y,from.z,to.x,to.y,to.z,this)) return hit();
        if(sweep.missing) {
            if(count==pending.length){expired++;remove(0);}
            double[] p=pending[count];times[count++]=tick;
            p[0]=from.x;p[1]=from.y;p[2]=from.z;p[3]=to.x;p[4]=to.y;p[5]=to.z;
        }
        return null;
    }
    private Vec3 hit(){return new Vec3(sweep.hitX,sweep.hitY,sweep.hitZ);}
    private void remove(int i){
        double[] reusable=pending[i];
        for(int j=i;j<count-1;j++){pending[j]=pending[j+1];times[j]=times[j+1];}
        pending[--count]=reusable;
    }
    @Override public int applyAsInt(int x,int z){
        if(level.getChunkSource().getChunkNow(x,z)!=null) return Integer.MAX_VALUE;
        var sample=AmmoBaseHeightService.peekChunkFree(level,x,z);
        if(sample!=null) return sample.maxHeight();
        AmmoBaseHeightService.offerChunkFree(level,x,z);
        return Integer.MIN_VALUE;
    }
}
