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
    boolean pendingAtOrBefore(long tick){return count>0 && times[0]<=tick;}

    ChunkFreeImpact check(Vec3 from,Vec3 to,long tick) {
        ChunkFreeImpact best=null;
        for(int i=0;i<count;) {
            double[] p=pending[i];
            // A column can become loaded after this segment was flown. Vanilla did not
            // check that historical segment, so returning MAX_VALUE alone would lose it.
            var exact=loadedHit(new Vec3(p[0],p[1],p[2]),new Vec3(p[3],p[4],p[5]),times[i]);
            best=ChunkFreeImpact.first(best,exact);
            if(sweep.sweep(p[0],p[1],p[2],p[3],p[4],p[5],this,exact==null?1:exact.fraction())) best=ChunkFreeImpact.first(best,hit(times[i]));
            if(!sweep.missing || tick-times[i]>40 || tick<times[i]) {
                if(sweep.missing) expired++;
                remove(i);
            } else i++;
        }
        // Finish old low-altitude segments above, but do not enqueue impossible high-sky contacts.
        if (Double.isFinite(from.y) && Double.isFinite(to.y)
                && Math.min(from.y,to.y)>level.getMaxBuildHeight()) return best;
        var exact=loadedHit(from,to,tick);
        best=ChunkFreeImpact.first(best,exact);
        if(sweep.sweep(from.x,from.y,from.z,to.x,to.y,to.z,this,exact==null?1:exact.fraction())) best=ChunkFreeImpact.first(best,hit(tick));
        if(sweep.missing) {
            if(count==pending.length){expired++;remove(0);}
            double[] p=pending[count];times[count++]=tick;
            p[0]=from.x;p[1]=from.y;p[2]=from.z;p[3]=to.x;p[4]=to.y;p[5]=to.z;
        }
        return best;
    }
    private ChunkFreeImpact loadedHit(Vec3 from,Vec3 to,long tick){
        // This helper reads only resident world columns and real block collision shapes.
        var hit=com.yourname.radaraddon.vs2.WorldShipRayClip.clipWorld(level,from,to);
        if(hit.miss())return null;
        Vec3 delta=to.subtract(from);
        double fraction=delta.lengthSqr()<1e-12?0:Math.max(0,Math.min(1,hit.location().subtract(from).dot(delta)/delta.lengthSqr()));
        return new ChunkFreeImpact(tick,fraction,hit.toBlockHit(),0);
    }
    private ChunkFreeImpact hit(long tick){
        Vec3 point=new Vec3(sweep.hitX,sweep.hitY,sweep.hitZ);
        return new ChunkFreeImpact(tick,sweep.hitFraction,new net.minecraft.world.phys.BlockHitResult(point,
                net.minecraft.core.Direction.UP,net.minecraft.core.BlockPos.containing(point),false),0);
    }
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
