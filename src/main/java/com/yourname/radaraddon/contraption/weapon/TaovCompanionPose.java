package com.yourname.radaraddon.contraption.weapon;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity.ContraptionRotationState;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.foundation.utility.VecHelper;
import com.verr1.taov.blocks.cannon_companion.CannonCompanionBlockEntity;
import com.verr1.taov.mixinduck.ICannonAccess;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/** TAOV's render frame also owns aim, hit testing and collision. Assembly placement stays unchanged. */
public final class TaovCompanionPose {
    private static final String TYPE="com.verr1.taov.blocks.cannon_companion.CannonCompanionContraptionEntity";
    private static final TaovCompanionFieldCache FIELDS=new TaovCompanionFieldCache();
    private static final Map<PitchOrientedContraptionEntity, Vec3> MOUNT_OFFSETS=Collections.synchronizedMap(new WeakHashMap<>());
    private TaovCompanionPose() {}

    /** Record mountPos - companionPivot for multi-mount CBC barrels orbiting a TAOV companion turret. */
    private static void syncMountOffsets(CannonCompanionBlockEntity turret, boolean multi) {
        var level=turret.getLevel();
        if(level==null || !multi)return;
        var pivot=turret.getBlockPos();
        var offsets=turret.getMountPos();
        if(offsets==null || offsets.isEmpty() || offsets.size()>12)return;
        for(var offset:offsets){
            if(offset==null || Math.abs(offset.getX())>12 || Math.abs(offset.getZ())>12 || offset.getY()!=0)continue;
            var pos=pivot.offset(offset);
            if(!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof ICannonAccess other))continue;
            var barrel=other.taov$getContraption();
            if(barrel==null || barrel.isRemoved())continue;
            if(offset.getX()==0 && offset.getZ()==0) MOUNT_OFFSETS.remove(barrel);
            else MOUNT_OFFSETS.put(barrel, new Vec3(offset.getX(), 0.0, offset.getZ()));
            if(barrel instanceof com.verr1.taov.mixinduck.IPitchOrientedAccess access)
                access.taov$setPivotOffset(-offset.getX(),-offset.getZ());
        }
    }

    /** Orbital pivot shift for a multi-mount CBC contraption orbiting a TAOV companion turret. */
    public static Vec3 orbitalShift(PitchOrientedContraptionEntity entity, float partial) {
        Vec3 mountOffset=MOUNT_OFFSETS.get(entity);
        if(mountOffset==null || mountOffset.lengthSqr()<1e-8)return Vec3.ZERO;
        float yawAngle=-Mth.lerp(partial, entity.prevYaw, entity.yaw)+entity.getYawOffset();
        if(!Float.isFinite(yawAngle))return Vec3.ZERO;
        return VecHelper.rotate(mountOffset, yawAngle, Direction.Axis.Y).subtract(mountOffset);
    }

    /** Global (shipyard/world) point for a CBC contraption, including TAOV multi-mount orbital pivot shift. */
    public static Vec3 toGlobalVector(PitchOrientedContraptionEntity entity, Vec3 local, float partial) {
        return entity.toGlobalVector(local, partial).add(orbitalShift(entity, partial));
    }
    public static boolean companion(AbstractContraptionEntity entity) {return entity.getClass().getName().equals(TYPE);}
    // Read both ends of CBC's own interpolation; a second chase on the housing lags during turns.
    public static void clientFrame(AbstractContraptionEntity shell) throws ReflectiveOperationException {
        if(!shell.level().isClientSide || !companion(shell))return;
        var f=FIELDS.get(shell.getClass());
        if(!f.valid())return;
        var pivot=(BlockPos)f.controller.get(shell);
        var level=shell.level();
        if(pivot==null || !level.hasChunkAt(pivot))return;
        var controller=level.getBlockEntity(pivot);
        if(!(controller instanceof CannonCompanionBlockEntity turret))return;
        BlockPos primary=pivot.relative(turret.leftDirection());
        if(!level.hasChunkAt(primary) || !(level.getBlockEntity(primary) instanceof ICannonAccess mount))return;
        var lead=mount.taov$getContraption();
        if(lead==null || lead.isRemoved() || !Float.isFinite(lead.prevYaw+lead.yaw))return;
        f.prevAngle.setDouble(shell,-lead.prevYaw);f.angle.setDouble(shell,-lead.yaw);f.yaw.setFloat(shell,lead.getYawOffset());
        if(!f.multi.getBoolean(shell))return;
        var offsets=turret.getMountPos();
        if(offsets.size()<2 || offsets.size()>12)return;
        for(var offset:offsets){
            var pos=pivot.offset(offset);
            if(Math.abs(offset.getX())>12 || Math.abs(offset.getZ())>12 || offset.getY()!=0 || !level.hasChunkAt(pos)
                    || !(level.getBlockEntity(pos) instanceof ICannonAccess other))continue;
            var barrel=other.taov$getContraption();
            if(barrel==null || barrel.isRemoved())continue;
            if(offset.getX()==0 && offset.getZ()==0) MOUNT_OFFSETS.remove(barrel);
            else MOUNT_OFFSETS.put(barrel, new Vec3(offset.getX(), 0.0, offset.getZ()));
            if(barrel instanceof com.verr1.taov.mixinduck.IPitchOrientedAccess access)
                access.taov$setPivotOffset(-offset.getX(),-offset.getZ());
            if(offsets.size()==4 && offsets.contains(new BlockPos(0,0,3)) && offsets.contains(new BlockPos(0,0,-2))
                    && offsets.contains(new BlockPos(0,0,2)) && offsets.contains(new BlockPos(0,0,-1))){
                barrel.prevYaw=lead.prevYaw;barrel.yaw=lead.yaw;
                barrel.prevPitch=lead.prevPitch;barrel.pitch=lead.pitch;
            }
        }
    }
    static boolean ready(AbstractContraptionEntity entity) {
        if(!companion(entity))return true;
        try {return prepare(entity);}
        catch(ReflectiveOperationException | RuntimeException failure) {
            ContraptionWeapons.warn("TAOV frame "+entity.getClass().getName(),failure);return false;
        }
    }
    /** Only reads already loaded blocks. Missing or detached controllers suspend the device. */
    public static boolean prepare(AbstractContraptionEntity entity) throws ReflectiveOperationException {
        TaovCompanionFields f=FIELDS.get(entity.getClass());
        if(!f.valid())return false;
        if(entity.level().isClientSide)return true;
        BlockPos position=(BlockPos)f.controller.get(entity);
        if(position==null || !entity.level().hasChunkAt(position))return false;
        if(!(entity.level().getBlockEntity(position) instanceof CannonCompanionBlockEntity controller)
                || !controller.isAttachedTo(entity))return false;
        syncMountOffsets(controller, f.multi.getBoolean(entity));
        BlockPos mountPosition=position.relative(controller.leftDirection());
        if(!entity.level().hasChunkAt(mountPosition))return false;
        if(!(entity.level().getBlockEntity(mountPosition) instanceof ICannonAccess mount))return false;
        var poce=mount.taov$getContraption();
        if(poce==null || poce.isRemoved())return false;
        float angle=-mount.taov$getYaw();
        float yaw=poce.getYawOffset();
        if(!Float.isFinite(angle)||!Float.isFinite(yaw))return false;
        controller.setAngle(angle);
        f.angle.setDouble(entity,angle);f.yaw.setFloat(entity,yaw);
        if(entity.getContraption()!=null && entity.getContraption().bounds!=null)
            entity.setBoundingBox(entity.getContraption().bounds.move(entity.getAnchorVec()));
        return true;
    }
    public static Vec3 offset(AbstractContraptionEntity entity) throws IllegalAccessException {
        TaovCompanionFields f=FIELDS.get(entity.getClass());
        if(!f.valid())return Vec3.ZERO;
        return f.multi.getBoolean(entity)?Vec3.ZERO:Vec3.atLowerCornerOf(((Direction)f.left.get(entity)).getNormal());
    }
    public static Vec3 rotate(AbstractContraptionEntity entity,Vec3 vector,float partial,boolean inverse)
            throws ReflectiveOperationException {
        TaovCompanionFields f=FIELDS.get(entity.getClass());
        if(!f.valid())return null; // Let the Mixin continue into TAOV's own rotation.
        float angle=f.interpolatedAngle(entity,partial)+f.yaw.getFloat(entity);
        return VecHelper.rotate(vector,inverse?-angle:angle,((Direction)f.axis.get(entity)).getAxis());
    }
    public static ContraptionRotationState rotation(AbstractContraptionEntity entity) throws IllegalAccessException {
        TaovCompanionFields f=FIELDS.get(entity.getClass());
        if(!f.valid())return null;
        float angle=(float)f.angle.getDouble(entity)+f.yaw.getFloat(entity);
        ContraptionRotationState result=new ContraptionRotationState();
        switch(((Direction)f.axis.get(entity)).getAxis()) {
            case X -> result.xRotation=angle;
            case Y -> result.yRotation=angle;
            case Z -> result.zRotation=angle;
        }
        return result;
    }
    public static StructureTransform disassembly(AbstractContraptionEntity entity) throws IllegalAccessException {
        TaovCompanionFields f=FIELDS.get(entity.getClass());
        if(!f.valid())return null;
        // TAOV already adds left when disassembling. Use raw position, not the corrected anchor, exactly once.
        BlockPos offset=BlockPos.containing(entity.position().add(.5,.5,.5));
        if(!f.multi.getBoolean(entity))offset=offset.relative((Direction)f.left.get(entity));
        return new StructureTransform(offset,0,0,0);
    }
}

