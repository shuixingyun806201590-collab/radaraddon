package com.yourname.radaraddon.contraption.weapon;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity.ContraptionRotationState;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.foundation.utility.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** TAOV's render frame also owns aim, hit testing and collision. Assembly placement stays unchanged. */
public final class TaovCompanionPose {
    private static final String TYPE="com.verr1.taov.blocks.cannon_companion.CannonCompanionContraptionEntity";
    private static final TaovCompanionFieldCache FIELDS=new TaovCompanionFieldCache();
    private TaovCompanionPose() {}
    public static boolean companion(AbstractContraptionEntity entity) {return entity.getClass().getName().equals(TYPE);}
    // Read both ends of CBC's own interpolation; a second chase on the housing lags during turns.
    public static void clientFrame(AbstractContraptionEntity shell) throws ReflectiveOperationException {
        if(!shell.level().isClientSide || !companion(shell))return;
        var f=FIELDS.get(shell.getClass());
        var pivot=(BlockPos)f.controller.get(shell);
        var level=shell.level();
        if(pivot==null || !level.hasChunkAt(pivot))return;
        var controller=level.getBlockEntity(pivot);
        if(!(controller instanceof com.verr1.taov.blocks.cannon_companion.CannonCompanionBlockEntity turret))return;
        BlockPos primary=pivot.relative(turret.leftDirection());
        if(!level.hasChunkAt(primary) || !(level.getBlockEntity(primary) instanceof com.verr1.taov.mixinduck.ICannonAccess mount))return;
        var lead=mount.taov$getContraption();
        if(lead==null || lead.isRemoved() || !Float.isFinite(lead.prevYaw+lead.yaw))return;
        f.prevAngle.setDouble(shell,-lead.prevYaw);f.angle.setDouble(shell,-lead.yaw);f.yaw.setFloat(shell,lead.getYawOffset());
        if(!f.multi.getBoolean(shell))return;
        var offsets=turret.getMountPos();
        if(offsets.size()<2 || offsets.size()>12)return;
        for(var offset:offsets){
            var pos=pivot.offset(offset);
            if(Math.abs(offset.getX())>12 || Math.abs(offset.getZ())>12 || offset.getY()!=0 || !level.hasChunkAt(pos)
                    || !(level.getBlockEntity(pos) instanceof com.verr1.taov.mixinduck.ICannonAccess other))continue;
            var barrel=other.taov$getContraption();
            if(barrel==null || barrel.isRemoved())continue;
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
        try {FIELDS.get(entity.getClass());return entity.level().isClientSide || prepare(entity);}
        catch(ReflectiveOperationException | RuntimeException failure) {
            ContraptionWeapons.warn("TAOV frame "+entity.getClass().getName(),failure);return false;
        }
    }
    /** Only reads already loaded blocks. Missing or detached controllers suspend the device. */
    public static boolean prepare(AbstractContraptionEntity entity) throws ReflectiveOperationException {
        if(entity.level().isClientSide)return true;
        TaovCompanionFields f=FIELDS.get(entity.getClass());
        BlockPos position=(BlockPos)f.controller.get(entity);
        if(position==null || !entity.level().hasChunkAt(position))return false;
        BlockEntity controller=entity.level().getBlockEntity(position);
        if(controller==null || !controller.getClass().getName().equals("com.verr1.taov.blocks.cannon_companion.CannonCompanionBlockEntity"))return false;
        if(!Boolean.TRUE.equals(controller.getClass().getMethod("isAttachedTo",AbstractContraptionEntity.class).invoke(controller,entity)))return false;
        Direction left=(Direction)controller.getClass().getMethod("leftDirection").invoke(controller);
        BlockPos mountPosition=position.relative(left);
        if(!entity.level().hasChunkAt(mountPosition))return false;
        BlockEntity mount=entity.level().getBlockEntity(mountPosition);
        if(mount==null)return false;
        Object cannon=mount.getClass().getMethod("taov$getContraption").invoke(mount);
        if(!(cannon instanceof AbstractContraptionEntity poce) || poce.isRemoved())return false;
        float angle=-((Number)mount.getClass().getMethod("taov$getYaw").invoke(mount)).floatValue();
        float yaw=poce.getYawOffset();
        if(!Float.isFinite(angle)||!Float.isFinite(yaw))return false;
        controller.getClass().getMethod("setAngle",double.class).invoke(controller,(double)angle);
        f.angle.setDouble(entity,angle);f.yaw.setFloat(entity,yaw);
        if(entity.getContraption()!=null && entity.getContraption().bounds!=null)
            entity.setBoundingBox(entity.getContraption().bounds.move(entity.getAnchorVec()));
        return true;
    }
    public static Vec3 offset(AbstractContraptionEntity entity) throws IllegalAccessException {
        TaovCompanionFields f=FIELDS.get(entity.getClass());
        return f.multi.getBoolean(entity)?Vec3.ZERO:Vec3.atLowerCornerOf(((Direction)f.left.get(entity)).getNormal());
    }
    public static Vec3 rotate(AbstractContraptionEntity entity,Vec3 vector,float partial,boolean inverse)
            throws ReflectiveOperationException {
        TaovCompanionFields f=FIELDS.get(entity.getClass());
        float angle=((Number)f.interpolated.invoke(entity,partial)).floatValue()+f.yaw.getFloat(entity);
        return VecHelper.rotate(vector,inverse?-angle:angle,((Direction)f.axis.get(entity)).getAxis());
    }
    public static ContraptionRotationState rotation(AbstractContraptionEntity entity) throws IllegalAccessException {
        TaovCompanionFields f=FIELDS.get(entity.getClass());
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
        // TAOV already adds left when disassembling. Use raw position, not the corrected anchor, exactly once.
        BlockPos offset=BlockPos.containing(entity.position().add(.5,.5,.5));
        TaovCompanionFields f=FIELDS.get(entity.getClass());
        if(!f.multi.getBoolean(entity))offset=offset.relative((Direction)f.left.get(entity));
        return new StructureTransform(offset,0,0,0);
    }
}

