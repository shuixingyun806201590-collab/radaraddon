package com.yourname.radaraddon.campaign;

import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.data.schematic.AISchematic;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkStatus;


/** Server-thread scheduler. Re-evaluate the actual blank on every attempt.
 * Never reserve a hull, load a chunk synchronously or keep a ticket while waiting. */
final class CampaignAirframes {
    final AircraftStaging staging = new AircraftStaging();
    private int refreshCursor;
    private Method start;
    private long publishedAt = Long.MIN_VALUE;
    private boolean incompatible;

    boolean prepare(ServerLevel level, CampaignSavedData data, CampaignUnit u, boolean mate) {
        u.pendingFrame = null;
        if (incompatible) return true;
        var pool = AIServer.MANAGER;
        int sep = u.blueprint.indexOf(':');
        if (pool == null || sep < 1) return true;
        SchematicKey key = new SchematicKey(u.blueprint.substring(0,sep),u.blueprint.substring(sep+1));
        AISchematic source = AIServer.SCHEMATICS_MANAGER.getLoaded(key);
        if (source == null) return true;
        try {
            var job=staging.request(u,key,source,data.clock,true);
            if (job==null || !job.done) {
                // Time spent compiling a large template does not consume the hull timeout.
                u.assemblyUntil=data.clock+100;
                return waitFor(level,data,u,mate);
            }
            AircraftLayout layout=job.layout();
            if (publishedAt == level.getGameTime()) return waitFor(level,data,u,mate);
            CampaignAirframe fallback = null, cold = null;
            for (long id : pool.listAvailableAI()) {
                if (pool.getLevelOf(id).orElse(null)!=level || !pool.isAI(id)) continue;
                var ship = pool.getShipOf(id).orElse(null);
                var stored = pool.getDataOf(id).orElse(null);
                if (ship == null || stored == null || stored.center==null || stored.storageSchematic==null) continue;
                BlockPos center = stored.center;
                if (!VsPhysics.isShipyardBlock(level,center)) continue;
                if (layout != null && (center.getY()+layout.minY<level.getMinBuildHeight()
                        || center.getY()+layout.maxY>=level.getMaxBuildHeight())) continue;
                if (layout != null && !ready(level,center,layout,false)) {
                    if (cold==null) cold = new CampaignAirframe(id,center,source,key,layout,job.batch);
                    continue;
                }
                if (VsPhysics.shipId(VsPhysics.shipAt(level,center)) != id) continue;
                if (layout!=null && "taov-blank".equals(stored.storageSchematic.getFullName())
                        && pristine(level,ship,center)) {
                    u.pendingFrame = new CampaignAirframe(id,center,source,key,layout,job.batch);
                    handoff(data,job,id);
                    return true;
                }
                if (fallback == null) fallback = new CampaignAirframe(id,center,source,key,null,null);
            }
            if (cold != null) {
                ready(level,cold.center(),layout,true);
                return waitFor(level,data,u,mate);
            }
            // Non-blank or recycled large hulls require clearing the previous volume.
            // Keep the existing format-specific repair path on that exact id only.
            if (fallback != null) {
                u.pendingFrame = fallback;
                handoff(data,job,fallback.id());
                return true;
            }
            return waitFor(level,data,u,mate);
        } catch (ReflectiveOperationException | LinkageError err) {
            incompatible = true;
            RadarAddonMod.LOGGER.warn("[Flight85] incompatible chunk dispatcher; reverting before claim",err);
            return true;
        }
    }

    private void handoff(CampaignSavedData data, AircraftStaging.Job job,long id) {
        staging.consume(job,data.clock);
        var s=job.slices;
        RadarAddonMod.LOGGER.info("[Assembly89] {} ship={} ageTicks={} slices={} steps={} prepUs={} peakSliceUs={} worstOpUs={} staged={}",
                job.name,id,data.clock-job.created,s.slices,s.steps,s.spent/1000,s.peak/1000,s.worst/1000,job.batch!=null);
    }

    // VS versions disagree on inclusive max vs exclusive max. Verify actual
    // occupancy around the anchor, not just a particular box convention.
    private static boolean pristine(ServerLevel level, Object ship, BlockPos c) {
        var box=VsPhysics.localBounds(ship);
        int x=c.getX(),y=c.getY(),z=c.getZ();
        if (box==null || box.minX<x-1 || box.minY<y-1 || box.minZ<z-1
                || box.maxX>x+1 || box.maxY>y+1 || box.maxZ>z+1) return false;
        return CampaignHullVolume.scan(level,x-1,y-1,z-1,x+1,y+1,z+1,false,false)==1
                && !level.getBlockState(c).isAir();
    }

    private boolean ready(ServerLevel l, BlockPos c, AircraftLayout layout, boolean refresh) throws ReflectiveOperationException {
        // Include the neighbour ring for devices at chunk edges. Only ask vanilla
        // for the same short-lived FULL futures used by relocation, never force-load the yard.
        int x0=(c.getX()+layout.minX-1)>>4, x1=(c.getX()+layout.maxX+1)>>4;
        int z0=(c.getZ()+layout.minZ-1)>>4, z1=(c.getZ()+layout.maxZ+1)>>4;
        var cache=l.getChunkSource();
        boolean done=true;
        int depth=z1-z0+1, count=(x1-x0+1)*depth, issued=0;
        int first=refresh ? refreshCursor%count : 0;
        for (int n=0;n<count;n++) {
            int ix=(first+n)%count, x=x0+ix/depth, z=z0+ix%depth;
            if (cache.getChunkNow(x,z)!=null) continue;
            if (!refresh) return false;
            done=false;
            if (start==null) start=CampaignBlankPreparation.dispatcher();
            start.invoke(cache,x,z,ChunkStatus.FULL,true);
            refreshCursor=ix+1;
            if (++issued>=4) break;
        }
        return done;
    }

    private boolean waitFor(ServerLevel l, CampaignSavedData data, CampaignUnit u, boolean mate) {
        if (u.assemblyUntil<0) u.assemblyUntil=data.clock+100;
        if (data.clock>=u.assemblyUntil) {
            u.assemblyUntil=-1;
            u.diagnostic="airframe_not_ready";
            RadarAddonMod.LOGGER.warn("[Flight85] {} no prepared shipyard slot in {}",u.blueprint,l.dimension().location());
        } else {
            u.diagnostic=CampaignAssembly.WAIT;
            data.hullSupply.request(u,data.clock,mate);
        }
        return false;
    }

    com.verr1.taov.unstable.management.AISpawnResult publish(ServerLevel l, CampaignAirframe frame,
            net.minecraft.world.phys.Vec3 pos, com.verr1.taov.foundation.data.battles.AIVehicleBlackboard info) {
        publishedAt=l.getGameTime();
        CampaignJournalPacer.assembling();
        try {
            return frame.publish(l,pos,info);
        } catch (RuntimeException ex) {
            if (frame.layout()!=null) staging.invalidate(frame.source());
            throw ex;
        }
    }
}
