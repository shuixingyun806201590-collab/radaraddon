package com.yourname.radaraddon.observer;

import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Bounded discovery with separate refresh of already visible contacts, even for a very large TWS set. */
final class ReplayRadarSweep {
    private static final int DISCOVERY_STEPS=128;
    private final Set<ReplayRadarContact> held=new LinkedHashSet<>();
    private Iterator<BlockPos> sensors;
    private Iterator<Long> targets=Collections.emptyIterator();
    private BlockPos sensor;

    void sample(ServerLevel level){
        for(Iterator<ReplayRadarContact> it=held.iterator();it.hasNext();){
            ReplayRadarContact c=it.next();
            if(RadarRegistry.getLocksAt(level,c.sensor()).contains(c.target())&&publish(level,c))continue;
            ReplayCombatEvents.unlock(level,ReplayCombatHooks.radarKey(c.sensor(),c.target()));
            it.remove();
        }
        if(sensors==null)sensors=RadarRegistry.getTrackingRadars(level).keySet().iterator();
        for(int work=0;work<DISCOVERY_STEPS&&held.size()<ReplayCombatBatch.MAX_LOCKS;work++){
            if(targets.hasNext()){
                ReplayRadarContact c=new ReplayRadarContact(sensor,targets.next());
                // The registry can replace this set while the cursor waits between ticks.
                if(!held.contains(c)&&RadarRegistry.getLocksAt(level,sensor).contains(c.target())&&publish(level,c))held.add(c);
            }else if(sensors.hasNext()){
                sensor=sensors.next();targets=RadarRegistry.getLocksAt(level,sensor).iterator();
            }else{
                sensors=null;break;
            }
        }
    }
    private static boolean publish(ServerLevel level,ReplayRadarContact c){
        if(c.target()<=0)return false;
        // Registry rows also serve AI pre-lock warnings and sonar. Only real RF devices
        // with this target settled may establish a replay edge here.
        var device=ExistingBlockEntities.get(level,c.sensor());
        boolean settled=device instanceof AirborneRadarBlockEntity airborne
                ? airborne.isPowered()&&airborne.hasSettledRadarLock(c.target())
                : TrackingRadarBlockEntity.of(device) instanceof TrackingRadarBlockEntity tracking
                    &&tracking.isPowered()&&tracking.isLockSettled()&&tracking.getLockedShipId()==c.target();
        if(!settled)return false;
        Object ship=VsPhysics.shipAt(level,c.sensor());
        long source=VsPhysics.shipId(ship);
        if(source==c.target()||ship!=null&&source<=0)return false;
        if(ship==null && (VsPhysics.isShipyardBlock(level,c.sensor())||!level.hasChunkAt(c.sensor())))return false;
        var target=VsShipCache.get(level,c.target());
        if(target.isEmpty())return false;
        Vec3 from=Vec3.atCenterOf(c.sensor());
        if(ship!=null)from=VsPhysics.pointToWorld(ship,from,false);
        if(from==null)return false;
        ReplayCombatEvents.lock(level,ReplayCombatHooks.radarKey(c.sensor(),c.target()),source,c.target(),from,target.get().pos(),12);
        return true;
    }
}
