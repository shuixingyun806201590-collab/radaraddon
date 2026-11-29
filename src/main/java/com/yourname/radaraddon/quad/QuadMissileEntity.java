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

    @Override public void tick() {
        super.tick();
        if (level().isClientSide || !isAlive() || rack == null || entityData.get(OPEN_TIME) >= 0) return;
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
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("QuadRack")) setRack(BlockPos.of(tag.getLong("QuadRack")),
                Direction.from3DDataValue(tag.getInt("QuadFacing")), tag.getInt("QuadSlot") & 3);
        entityData.set(OPEN_TIME, tag.contains("QuadOpenTime") ? tag.getLong("QuadOpenTime") : -1L);
    }
}
