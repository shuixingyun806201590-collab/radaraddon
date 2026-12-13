package com.yourname.radaraddon.ai.ground.debris;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import com.mojang.logging.LogUtils;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.contraption.weapon.TaovCompanionPose;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/** One-shot handover of the live CBC gun and its exact TAOV companion into an inert thrown-turret entity. */
public final class GroundTurretBlowoff {
    private static final Logger LOG=LogUtils.getLogger();
    private static final Set<UUID> IN_PROGRESS=new HashSet<>();
    private GroundTurretBlowoff(){}

    /**
     * Server thread, before the cannon mount's native onRemove/disassemble. False leaves original controllers/entities intact.
     * The caller owns the persistent death latch and disables all AI controls before calling; this method never revives a hull.
     */
    public static boolean detach(ServerLevel level,long shipId,BlockPos mount) {
        if(level==null || mount==null || shipId<=0 || !VsPhysics.isLiveLevel(level) || ThrownTurretContent.TURRET==null)return false;
        Object ship=VsPhysics.loadedShipById(level,shipId);
        Level raw=ship==null?null:VsPhysics.shipLevel(level,ship);
        if(!(raw instanceof ServerLevel yard) || VsPhysics.shipId(VsPhysics.shipAt(yard,mount))!=shipId)return false;
        TurretNativeDetach binding;
        try { binding=TurretNativeDetach.find(yard,mount); }
        catch(ReflectiveOperationException | RuntimeException error) { LOG.warn("[turret-blowoff] native preflight for ship {} failed",shipId,error);return false; }
        if(binding==null || !IN_PROGRESS.add(binding.gun.getUUID()))return false;
        ThrownTurretEntity wreck=null;
        boolean committed=false;
        try {
            List<TurretDebrisPart> captured=new ArrayList<>();
            Vec3 sum=Vec3.ZERO;int count=0;
            for(AbstractContraptionEntity part:binding.parts()) {
                if(part.level()!=yard || part.isRemoved() || part.getContraption()==null)return false;
                if(TaovCompanionPose.companion(part) && !TaovCompanionPose.prepare(part))return false;
                Vec3 origin=point(part,ship,Vec3.ZERO);
                Vec3 x=point(part,ship,new Vec3(1,0,0)).subtract(origin);
                Vec3 y=point(part,ship,new Vec3(0,1,0)).subtract(origin);
                Vec3 z=point(part,ship,new Vec3(0,0,1)).subtract(origin);
                List<TurretDebrisCell> cells=new ArrayList<>();
                if(part.getContraption().getBlocks().size()>TurretDebrisSnapshot.MAX_BLOCKS)return false;
                // Stable order also keeps the bounded support-point contact buckets deterministic after reload.
                var entries=new ArrayList<>(part.getContraption().getBlocks().entrySet());
                entries.sort(java.util.Map.Entry.comparingByKey());
                for(var entry:entries) {
                    var info=entry.getValue();if(info.state().isAir())continue;
                    if(++count>TurretDebrisSnapshot.MAX_BLOCKS)return false;
                    CompoundTag visual=info.nbt();
                    BlockEntity live=part.getContraption().presentBlockEntities.get(entry.getKey());
                    if(live!=null && live.getBlockState().getBlock()==info.state().getBlock()){
                        CompoundTag current=live.saveWithFullMetadata();
                        // A partially initialized virtual BE must not erase the original skin.
                        if(visual!=null)for(String field:List.of("Material","material_data","EnableCT"))
                            if(visual.contains(field)&&(!current.contains(field)||(!field.equals("EnableCT")&&current.getCompound(field).isEmpty())))
                                current.put(field,visual.get(field).copy());
                        visual=current;
                    }
                    cells.add(new TurretDebrisCell(entry.getKey(),info.state(),visual));
                    Vec3 center=Vec3.atCenterOf(entry.getKey());
                    sum=sum.add(origin).add(x.scale(center.x)).add(y.scale(center.y)).add(z.scale(center.z));
                }
                if(!cells.isEmpty())captured.add(new TurretDebrisPart(origin,x,y,z,cells));
            }
            if(count==0)return false;
            Vec3 center=sum.scale(1.0/count);
            if(!TurretDebrisSnapshot.finite(center) || Math.abs(center.x)>3e7 || Math.abs(center.z)>3e7)return false;
            List<TurretDebrisPart> relative=new ArrayList<>();
            for(TurretDebrisPart part:captured)relative.add(part.relativeTo(center));
            TurretDebrisSnapshot snapshot=new TurretDebrisSnapshot(relative);
            Vec3 velocity=VsPhysics.pointVelocity(ship,center);
            if(!TurretDebrisSnapshot.finite(velocity))return false;
            if(velocity.length()>40)velocity=velocity.normalize().scale(40);
            // The airburst is deterministic for this native gun. No projectile, inventory or live weapon enters the wreck.
            double angle=(binding.gun.getUUID().getLeastSignificantBits()&65535)*Math.PI*2/65536.0;
            Vec3 launch=velocity.add(3*Math.cos(angle),10,3*Math.sin(angle));
            wreck=new ThrownTurretEntity(ThrownTurretContent.TURRET,level);
            wreck.initialize(snapshot,center,launch,new Vec3(1.05,.35,.65),shipId,binding.gun.getUUID());
            if(!binding.current() || !level.addFreshEntity(wreck) || wreck.isRemoved())return false;
            // EntityJoinLevel callbacks can mutate controllers; do not retire a replacement gun after such a callback.
            if(!binding.current())return false;
            binding.clear();
            committed=true;
            for(AbstractContraptionEntity part:binding.parts())retire(part);
            binding.dirty();
            return true;
        } catch(ReflectiveOperationException | RuntimeException error) {
            LOG.warn("[turret-blowoff] snapshot/handover for ship {} failed (committed={})",shipId,committed,error);
            return committed;
        } finally {
            if(!committed && wreck!=null && !wreck.isRemoved())wreck.discard();
            IN_PROGRESS.remove(binding.gun.getUUID());
        }
    }

    private static Vec3 point(AbstractContraptionEntity part,Object ship,Vec3 local) {
        Vec3 carried=part.toGlobalVector(local,1);
        Object frame=VsPhysics.shipAt(part.level(),BlockPos.containing(carried));
        Vec3 result=frame!=null && VsPhysics.shipId(frame)==VsPhysics.shipId(ship)?VsPhysics.pointToWorld(ship,carried,false):carried;
        if(!TurretDebrisSnapshot.finite(result))throw new IllegalArgumentException("turret world pose");
        return result;
    }
    private static void retire(AbstractContraptionEntity part) {
        try {
            if(part.getContraption()!=null)part.getContraption().disassembled=true;
            ContraptionWeapons.forget(part);
            part.ejectPassengers();part.discard();
        }
        catch(RuntimeException error) {
            // A third-party actor stop must not leave a second armed/rendered copy after ownership has transferred.
            LOG.warn("[turret-blowoff] native actor cleanup failed for {}; forcing entity removal",part.getUUID(),error);
        } finally { if(!part.isRemoved())part.setRemoved(Entity.RemovalReason.DISCARDED); }
    }
}
