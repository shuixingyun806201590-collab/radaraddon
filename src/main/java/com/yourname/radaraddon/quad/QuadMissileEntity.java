package com.yourname.radaraddon.quad;

import com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class QuadMissileEntity extends OrdinanceMissileEntity {
    private static final EntityDataAccessor<Long> OPEN_TIME = SynchedEntityData.defineId(QuadMissileEntity.class, EntityDataSerializers.LONG);
    private BlockPos rack;
    private Direction facing = Direction.SOUTH;
    private int slot;
    private java.util.UUID movingRack;
    private BlockPos movingLocal;
    private Vec3 exitOrigin,exitAxis;

    public QuadMissileEntity(EntityType<? extends QuadMissileEntity> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(OPEN_TIME, -1L);
    }

    void setRack(BlockPos pos, Direction facing, int slot) {
        this.rack = pos.immutable();
        this.facing = facing;
        this.slot = slot;
    }
    void setMovingRack(com.simibubi.create.content.contraptions.AbstractContraptionEntity entity,BlockPos local) {
        movingRack=entity.getUUID();movingLocal=local.immutable();
        updateExit(entity);
    }
    private void updateExit(com.simibubi.create.content.contraptions.AbstractContraptionEntity entity) {
        if(!(level() instanceof net.minecraft.server.level.ServerLevel server) || entity.getContraption()==null || entity.getContraption().anchor==null) return;
        var mount=new QuadMount(server,entity,movingLocal);
        Vec3 local=QuadSlots.center(movingLocal,facing,slot),base=mount.worldPoint(local),tip=mount.worldPoint(local.add(QuadSlots.vector(facing)));
        if(base!=null && tip!=null && Double.isFinite(base.lengthSqr()) && Double.isFinite(tip.lengthSqr()) && tip.distanceToSqr(base)>1e-8) {
            exitOrigin=base;exitAxis=tip.subtract(base).normalize();
        }
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide || !isAlive() || rack == null || entityData.get(OPEN_TIME) >= 0) return;
        if(movingRack!=null) {
            var server=(net.minecraft.server.level.ServerLevel)level();
            if(server.getEntity(movingRack) instanceof com.simibubi.create.content.contraptions.AbstractContraptionEntity entity && !entity.isRemoved()) updateExit(entity);
            // A despawned/stowed source cannot turn this into a shipyard ray. Keep its last measured world pose.
            if(exitOrigin!=null && exitAxis!=null && QuadWingClearance.clear(position().subtract(exitOrigin),exitAxis,segmentCount()))
                entityData.set(OPEN_TIME,level().getGameTime());
            return;
        }
        Object ship = VsPhysics.shipAt(level(), rack);
        Vec3 center = ship == null ? position() : VsPhysics.pointToLocal(ship, position(), false);
        if (center == null) return;
        Vec3 offset = center.subtract(QuadSlots.center(rack, facing, slot));
        // Centre starts (length - 1)/2 in front of the engine frame. Wait one full length of travel.
        if (offset.dot(QuadSlots.vector(facing)) >= 1.5 * segmentCount() - 0.5)
            entityData.set(OPEN_TIME, level().getGameTime());
    }

    public float wingAngle(float partial) {
        long start = entityData.get(OPEN_TIME);
        if (start < 0) return 0;
        float t = Mth.clamp((level().getGameTime() - start + partial) / 14.4F, 0, 1);
        return -90 * t * t * (3 - 2 * t);
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (rack != null) {
            tag.putLong("QuadRack", rack.asLong());
            tag.putInt("QuadFacing", facing.get3DDataValue());
            tag.putInt("QuadSlot", slot);
        }
        tag.putLong("QuadOpenTime", entityData.get(OPEN_TIME));
        if(movingRack!=null && movingLocal!=null && exitOrigin!=null && exitAxis!=null) {
            tag.putUUID("QuadMovingRack",movingRack);tag.putLong("QuadMovingLocal",movingLocal.asLong());
            tag.putDouble("QuadExitX",exitOrigin.x);tag.putDouble("QuadExitY",exitOrigin.y);tag.putDouble("QuadExitZ",exitOrigin.z);
            tag.putDouble("QuadExitDX",exitAxis.x);tag.putDouble("QuadExitDY",exitAxis.y);tag.putDouble("QuadExitDZ",exitAxis.z);
        }
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("QuadRack")) setRack(BlockPos.of(tag.getLong("QuadRack")),
                Direction.from3DDataValue(tag.getInt("QuadFacing")), tag.getInt("QuadSlot") & 3);
        entityData.set(OPEN_TIME, tag.contains("QuadOpenTime") ? tag.getLong("QuadOpenTime") : -1L);
        movingRack=null;movingLocal=null;exitOrigin=null;exitAxis=null;
        if(tag.hasUUID("QuadMovingRack")) {
            var origin=new Vec3(tag.getDouble("QuadExitX"),tag.getDouble("QuadExitY"),tag.getDouble("QuadExitZ"));
            var axis=new Vec3(tag.getDouble("QuadExitDX"),tag.getDouble("QuadExitDY"),tag.getDouble("QuadExitDZ"));
            if(Double.isFinite(origin.lengthSqr()) && Double.isFinite(axis.lengthSqr()) && axis.lengthSqr()>1e-8) {
                movingRack=tag.getUUID("QuadMovingRack");movingLocal=BlockPos.of(tag.getLong("QuadMovingLocal"));exitOrigin=origin;exitAxis=axis.normalize();
            }
        }
    }
}
