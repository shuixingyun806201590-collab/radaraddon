package com.yourname.radaraddon.munition;

import com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.world.RiderChunkGate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** Per-child preflight. Only the weapon's own sweep may confirm an impact. */
public final class ClusterFlight {
    private int waiting;

    /** Reserve all touched columns before committing velocity, arming time or a split.
     * High flight may clear the terrain envelope, never a ship ray or the final fuse point.
     * Leases share the server budget and expire after OWNER_TTL without a renewal. */
    public boolean ready(ServerLevel level, Entity source, Vec3 from, Vec3 to, double lookDown, boolean terminal) {
        if (!Double.isFinite(from.x+from.y+from.z+to.x+to.y+to.z)
                || VS2ShipOps.looksLikeShipyardCoord(from) || VS2ShipOps.looksLikeShipyardCoord(to)
                || ++waiting > 3600) {
            source.discard();
            return false;
        }
        int x0 = (int)Math.floor(Math.min(from.x,to.x)) >> 4, x1 = (int)Math.floor(Math.max(from.x,to.x)) >> 4;
        int z0 = (int)Math.floor(Math.min(from.z,to.z)) >> 4, z1 = (int)Math.floor(Math.max(from.z,to.z)) >> 4;
        if (x1-x0 > 8 || z1-z0 > 8) {
            source.discard();
            return false;
        }
        boolean complete = true;
        boolean canCoast = !terminal && RiderChunkGate.chunkFree();
        double floor = Math.min(from.y, to.y-lookDown);
        for (int x=x0; x<=x1; x++) for (int z=z0; z<=z1; z++) {
            if (level.getChunkSource().getChunkNow(x,z) != null) continue;
            if (canCoast) {
                if (floor > level.getMaxBuildHeight()+2) continue;
                var sample = AmmoBaseHeightService.peekChunkFree(level,x,z);
                if (sample != null && floor > sample.maxHeight()+32) continue;
                if (sample == null && waiting <= 8 && AmmoBaseHeightService.offerChunkFree(level,x,z)) {
                    complete = false;
                    continue;
                }
            }
            complete = false;
            if (waiting == 1 || waiting == 9 || waiting % 12 == 0)
                AmmoChunkLeases.request(level,source.getUUID(),new ChunkPos(x,z),LeasePurpose.COLLISION);
        }
        return complete;
    }

    public void advanced() { waiting = 0; }
}
