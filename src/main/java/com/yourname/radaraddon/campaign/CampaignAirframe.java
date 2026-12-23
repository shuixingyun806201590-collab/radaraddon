package com.yourname.radaraddon.campaign;

import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.data.schematic.AISchematic;
import com.verr1.taov.unstable.data.schematic.SchematicDropSuppressor;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** One server-thread transaction. No save, packet or next tick sees a half-built fighter. */
record CampaignAirframe(long id, BlockPos center, AISchematic source, SchematicKey key, AircraftLayout layout, AircraftLayout.Batch batch) {
    AISpawnResult publish(ServerLevel l, Vec3 pos, AIVehicleBlackboard info) {
        var pool= AIServer.MANAGER;
        var ship=pool.getShipOf(id).orElse(null);
        if (ship==null || !pool.isInPool(id) || !pool.isAI(id) || pool.getLevelOf(id).orElse(null)!=l
                || !pool.getDataOf(id).map(v->center.equals(v.center)).orElse(false)
                || AIServer.SCHEMATICS_MANAGER.getLoaded(key)!=source) return AISpawnResult.NOT_AVAILABLE;
        var network = AIBlockNetwork.getOrCreate(ship);
        if (layout==null) {
            RadarAddonMod.LOGGER.info("[Flight85] {} recycled non-blank hull {}, compatibility repair",key.getFullName(),id);
            boolean ok = false;
            try {
                AISpawnResult r=pool.spawn(id,key,new Vector3d(pos.x,pos.y,pos.z),new Quaterniond(),new Vector3d(),new Vector3d());
                if (r.status==AISpawnResult.Status.SUCCESS && r.id==id) {
                    network.getAttachedData().set(TaovAISpawningUtils.AI_INFO,info);
                    ok=true;
                    return r;
                }
                return AISpawnResult.NOT_AVAILABLE;
            } finally {
                if (!ok && !pool.isInPool(id) && pool.getShipOf(id).orElse(null)==ship) {
                    if (!TaovAiBridge.purge(l,id)) RadarAddonMod.LOGGER.error("[Flight85] failed recycled slot cleanup {}",id);
                    pool.setDirty();
                }
            }
        }
        if (!TaovAiBridge.claimBlank(l,pool,id)) return AISpawnResult.NOT_AVAILABLE;
        AssemblyTrace trace=new AssemblyTrace();
        boolean published=false;
        try {
            var bounds=VsPhysics.localVoxelBounds(ship);
            network.onPreRepair();
            trace.preAt=System.nanoTime();
            try (var drops=SchematicDropSuppressor.suppressDrops()) {
                layout.install(l,source,bounds,center,id,batch,trace);
            }
            trace.gluedAt=System.nanoTime();
            network.onPostRepair();
            trace.postAt=System.nanoTime();
            if (!VsPhysics.teleportPose(l,ship,pos,new Quaterniond()))
                throw new IllegalStateException("airframe relocation failed");
            if (!VsPhysics.setStatic(ship,false)) throw new IllegalStateException("airframe remained static");
            network.onSpawn();
            network.getAttachedData().set(TaovAISpawningUtils.AI_INFO,info);
            pool.setDirty();
            published=true;
            RadarAddonMod.LOGGER.info("[Flight85] {} aircraft {} placed {} cells in {} us",key.getFullName(),id,layout.size(),(System.nanoTime()-trace.start)/1000);
            return new AISpawnResult(id);
        } catch (ReflectiveOperationException | LinkageError e) {
            throw new IllegalStateException("aircraft assembly "+key.getFullName(),e);
        } finally {
            if (!published) {
                // Never put a partial aircraft back into the shared pool or retry on a second hull.
                if (!TaovAiBridge.purge(l,id)) RadarAddonMod.LOGGER.error("[Flight85] check failed airframe cleanup {}",id);
                pool.setDirty();
            }
            trace.finish(id,published);
        }
    }
}
