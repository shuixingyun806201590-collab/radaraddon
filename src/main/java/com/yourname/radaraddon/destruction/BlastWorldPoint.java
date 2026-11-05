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
        // WP-1 (probe 11-03): shipAt can name a ship for a WORLD point (VS2ReflectionHelper falls back to the ships' world
        // boxes when the VS lookup does not answer). Sent through pointToWorld, a SAM air burst beside its target then
        // went off ~2.7e7 blocks away (|point| = the shipyard offset, rotated by the hull) and did nothing. Only a point
        // inside that ship's shipyard box (or, without one, inside the shipyard band) is a storage point.
        if(!storagePoint(ship,local)){
            TerminalDiag.note("blast_world_point_not_shipyard","blast point "+String.format(java.util.Locale.ROOT,"%.1f,%.1f,%.1f",local.x,local.y,local.z)
                +" is a world point; ship "+VsPhysics.shipId(ship)+" was named by a world-box fallback, kept as is");
            return local;
        }
        Vec3 world=VsPhysics.pointToWorld(ship,local,false);
        // Direct ship-to-world matrix; avoids the sim inverse that needs the ship anchor.
        if(world==null)world=VsPhysics.pointToWorld(ship,local,true);
        if(world==null||!Double.isFinite(world.x)||!Double.isFinite(world.y)||!Double.isFinite(world.z)){
            if(!level.isClientSide())RadarAddonLog.warn("[weapon-destruction] ship "+VsPhysics.shipId(ship)+" has no transform; blast at storage "+local+" abandoned");
            return null;
        }
        return world;
    }

    /** Is {@code p} in this ship's shipyard (its storage box, 2 blocks of slack; the claim band when the box is unknown)? */
    static boolean storagePoint(Object ship,Vec3 p){
        net.minecraft.world.phys.AABB yard=VsPhysics.localBounds(ship);
        if(yard!=null)return yard.inflate(2.0).contains(p);
        return com.yourname.radaraddon.vs2.ShipyardBand.maybeShipyardBlock((int)Math.floor(p.x),(int)Math.floor(p.z));
    }
}
