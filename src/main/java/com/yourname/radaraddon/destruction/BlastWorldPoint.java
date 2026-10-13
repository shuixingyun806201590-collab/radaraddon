package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import javax.annotation.Nullable;

/** Explicit conversion boundary for CBC block/storage contacts; no magnitude heuristics. */
public final class BlastWorldPoint {
    private BlastWorldPoint(){}
    /**
     * World-space blast point, or null when the managing ship has no usable transform (being
     * deleted/unloaded). Callers abandon the event: a guessed point would blast the far shipyard,
     * and throwing here ran inside projectile ticks and crashed the server/client.
     */
    @Nullable public static Vec3 worldOrNull(Level level,Vec3 local){
        if(local==null||!Double.isFinite(local.x)||!Double.isFinite(local.y)||!Double.isFinite(local.z))return null;
        Object ship=VsPhysics.shipAt(level,BlockPos.containing(local));
        if(ship==null)return local;
        Vec3 world=VsPhysics.pointToWorld(ship,local,false);
        // Direct ship-to-world matrix; avoids the sim inverse that needs the ship anchor.
        if(world==null)world=VsPhysics.pointToWorld(ship,local,true);
        if(world==null||!Double.isFinite(world.x)||!Double.isFinite(world.y)||!Double.isFinite(world.z)){
            if(!level.isClientSide())RadarAddonLog.warn("[weapon-destruction] ship "+VsPhysics.shipId(ship)+" has no transform; blast at storage "+local+" abandoned");
            return null;
        }
        return world;
    }
}
