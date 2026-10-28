package com.yourname.radaraddon.destruction;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * BLAST-4: one job's field cursor (DestructionJob.crater), transient. A checkpoint taken while it runs is compact, so a reload
 * re-runs the field from the request and no dose is added twice.
 */
final class DestructionCraterRun {
    /** Domain being filled and its next cell (plan index). */
    int domain,node;
    DestructionCraterPlan plan;
    /** Per plan cell of the current domain: energy lost on the way in, and lost per block in it. */
    float[] lost,rate;
    int baseX,baseY,baseZ;
    /** The blast direction in this domain's frame, for directional warheads; null = none. */
    Vec3 dir;
    /** Cells the job already holds per domain (absolute, core, jet, backface, and the field's own), by block position. */
    final Long2ObjectOpenHashMap<DestructionCell>[] held;
    final double[] out=new double[2];

    @SuppressWarnings("unchecked")
    DestructionCraterRun(List<DestructionDomain> domains,Iterable<DestructionCell> cells){
        held=new Long2ObjectOpenHashMap[domains.size()];
        for(int i=0;i<held.length;i++)held[i]=new Long2ObjectOpenHashMap<>();
        for(var cell:cells){
            int i=indexOf(domains,cell.ref.shipId(),cell.ref.dimension());
            if(i>=0)held[i].put(cell.ref.position(),cell);
        }
    }

    static int indexOf(List<DestructionDomain> domains,long shipId,String dimension){
        for(int i=0;i<domains.size();i++){var d=domains.get(i);if(d.shipId==shipId&&d.dimension.equals(dimension))return i;}
        return -1;
    }

    /** Arrays sized for this plan; reused across domains (every cell is written before its children read it). */
    void begin(DestructionCraterPlan plan,DestructionDomain frame,Vec3 direction,double directional){
        this.plan=plan;node=0;
        if(lost==null||lost.length<plan.size){lost=new float[plan.size];rate=new float[plan.size];}
        baseX=(int)Math.floor(frame.origin.x);baseY=(int)Math.floor(frame.origin.y);baseZ=(int)Math.floor(frame.origin.z);
        Vec3 d=directional==0||direction==null?null:frame.vector(direction.normalize());
        dir=d==null||d.lengthSqr()<1e-12?null:d.normalize();
    }
}
