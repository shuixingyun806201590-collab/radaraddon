package com.yourname.radaraddon.tank;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A missing or invalid override always restores automatic calibration. No session data is persisted. */
public final class TankSeatBlockEntity extends BlockEntity {
    private CompoundTag tuning = new CompoundTag();

    public TankSeatBlockEntity(BlockPos pos,BlockState state) {
        super(TankContent.SEAT_BE.get(),pos,state);
    }
    CompoundTag tuning() { return tuning; }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        tuning=tag.getCompound("Drive").copy();
    }
    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if(!tuning.isEmpty()) tag.put("Drive",tuning.copy());
    }
    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl && com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(sl)
                && getBlockState().getValue(TankCommandSeatBlock.POWERED)
                && !TankSeatSessions.occupied(sl,worldPosition)) powered(false);
    }
    void powered(boolean on) {
        BlockState state=getBlockState();
        if(level==null || isRemoved() || state.getValue(TankCommandSeatBlock.POWERED)==on) return;
        BlockState changed=state.setValue(TankCommandSeatBlock.POWERED,on);
        level.setBlock(worldPosition,changed,2);
        var ring=com.yourname.radaraddon.turret.TurretFrames.ringAt(level,worldPosition);
        if(ring!=null) ring.refreshStandIn(worldPosition,changed.setValue(com.yourname.radaraddon.turret.TurretRegistry.CARRIED,false));
    }
}
