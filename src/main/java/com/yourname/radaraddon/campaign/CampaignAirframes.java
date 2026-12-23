package com.yourname.radaraddon.campaign;

import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.data.schematic.AISchematic;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkStatus;


/** Server-thread scheduler. Re-evaluate the actual blank on every attempt.
 * Never reserve a hull, load a chunk synchronously or keep a ticket while waiting. */
final class CampaignAirframes {
    private final Map<AISchematic,AircraftLayout> layouts = new WeakHashMap<>();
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
            AircraftLayout layout = layouts.get(source);
            if (!layouts.containsKey(source)) {
                try {
                    layout = new AircraftLayout(source);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError err) {
                    RadarAddonMod.LOGGER.warn("[Flight85] unsupported aircraft {}; use existing builder",u.blueprint,err);
                }
                layouts.put(source,layout);
                if (layout != null) return waitFor(level,data,u,mate);
            }
            if (layout == null) return true;
            if (publishedAt == level.getGameTime()) return waitFor(level,data,u,mate);
            CampaignAirframe fallback = null;
            for (long id : pool.listAvailableAI()) {
                if (pool.getLevelOf(id).orElse(null)!=level || !pool.isAI(id)) continue;
                var ship = pool.getShipOf(id).orElse(null);
                var stored = pool.getDataOf(id).orElse(null);
                if (ship == null || stored == null || stored.center==null || stored.storageSchematic==null) continue;
                BlockPos center = stored.center;
                Object box = VsPhysics.localVoxelBounds(ship);
                if (box==null || !VsPhysics.isShipyardBlock(level,center)
                        || VsPhysics.shipId(VsPhysics.shipAt(level,center)) != id) continue;
                if (center.getY()+layout.minY<level.getMinBuildHeight()
                        || center.getY()+layout.maxY>=level.getMaxBuildHeight()) continue;
                boolean blank = "taov-blank".equals(stored.storageSchematic.getFullName())
                        && single(box,center);
                CampaignAirframe candidate = new CampaignAirframe(id,center,source,key,blank?layout:null);
                if (!blank) {
                    if (fallback == null) fallback = candidate;
                    continue;
                }
                if (!ready(level,center,layout)) return waitFor(level,data,u,mate);
                u.pendingFrame = candidate;
                return true;
            }
            // Non-blank or recycled large hulls require clearing the previous volume.
            // Keep the existing format-specific repair path on that exact id only.
            if (fallback != null) {
                u.pendingFrame = fallback;
                return true;
            }
            return waitFor(level,data,u,mate);
        } catch (ReflectiveOperationException | LinkageError err) {
            incompatible = true;
            RadarAddonMod.LOGGER.warn("[Flight85] incompatible chunk dispatcher; reverting before claim",err);
            return true;
        }
    }

    private static boolean single(Object box, BlockPos c) throws ReflectiveOperationException {
        Class<?> type=box.getClass();
        for(String prefix : new String[]{"min","max"}) {
            if ((Integer)type.getMethod(prefix+"X").invoke(box)!=c.getX()
                    || (Integer)type.getMethod(prefix+"Y").invoke(box)!=c.getY()
                    || (Integer)type.getMethod(prefix+"Z").invoke(box)!=c.getZ()) return false;
        }
        return true;
    }

    private boolean ready(ServerLevel l, BlockPos c, AircraftLayout layout) throws ReflectiveOperationException {
        // Include the neighbour ring for devices at chunk edges. Only ask vanilla
        // for the same short-lived FULL futures used by relocation, never force-load the yard.
        int x0=(c.getX()+layout.minX-1)>>4, x1=(c.getX()+layout.maxX+1)>>4;
        int z0=(c.getZ()+layout.minZ-1)>>4, z1=(c.getZ()+layout.maxZ+1)>>4;
        var cache=l.getChunkSource();
        boolean done=true;
        for (int x=x0;x<=x1;x++) for(int z=z0;z<=z1;z++) {
            if (cache.getChunkNow(x,z)!=null) continue;
            done=false;
            if (start==null) start=CampaignBlankPreparation.dispatcher();
            start.invoke(cache,x,z,ChunkStatus.FULL,true);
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

    void publishing(ServerLevel l) { publishedAt=l.getGameTime(); }
}
