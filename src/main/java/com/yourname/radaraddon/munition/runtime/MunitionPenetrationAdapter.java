package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.munitions.EarthPenetratorOps;
import com.yourname.radaraddon.munitions.WeaponSolids;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Seven iron-equivalent layers, using the exact world/ship cell. No entity movement or explosion. */
public final class MunitionPenetrationAdapter {
    private MunitionPenetrationAdapter() {}
    public static MunitionContactDecision commit(ServerLevel level,Entity entity,MunitionContact contact,MunitionContactState state) {
        if(!VS2ReflectionHelper.isLiveMinecraftLevel(level) || contact.hit()==null || contact.hit().miss())return MunitionContactDecision.WAIT;
        var cell=contact.hit().blockPos();
        if(cell==null || level.getChunkSource().getChunkNow(cell.getX()>>4,cell.getZ()>>4)==null)return MunitionContactDecision.WAIT;
        if(!state.valid() || state.sequence==0)throw new IllegalArgumentException("Invalid penetration state");
        if(!state.armed) { state.armed=true; state.remainingLayers=EarthPenetratorOps.IRON_LAYERS; }
        if(state.remainingLayers<=0)return MunitionContactDecision.DETONATE;
        if(state.appliedSequence==state.sequence)return MunitionContactDecision.CONTINUE;
        var block=level.getBlockState(cell);
        if(WeaponSolids.passesThrough(block))return MunitionContactDecision.CONTINUE;
        double cost=EarthPenetratorOps.logicalResistance(level,cell,block);
        if(!Double.isFinite(cost) || cost>=90 || cost>state.remainingLayers)return MunitionContactDecision.DETONATE;
        // Commit budget before invoking neighbor callbacks. A repeated sequence cannot punch twice.
        state.remainingLayers=Math.max(0,state.remainingLayers-cost);
        state.appliedSequence=state.sequence;
        EarthPenetratorOps.logicalPunch(level,cell);
        if(!WeaponSolids.passesThrough(level.getBlockState(cell)) || state.remainingLayers<=0)return MunitionContactDecision.DETONATE;
        return MunitionContactDecision.PENETRATE;
    }
}
