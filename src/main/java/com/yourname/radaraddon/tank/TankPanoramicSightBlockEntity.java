package com.yourname.radaraddon.tank;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Only the short arc of the independent head rotates, relative to its block on the turning part. */
public final class TankPanoramicSightBlockEntity extends BlockEntity {
    private float previous,angle;
    private long received=-1;
    public TankPanoramicSightBlockEntity(BlockPos pos,BlockState state) {
        super(TankContent.PANORAMA_BE.get(),pos,state);
    }
    public float yaw(float partial) {
        if(level==null || received<0) return angle;
        float t=Mth.clamp((level.getGameTime()-received+partial)*.5f,0,1);
        return Mth.rotLerp(t,previous,angle);
    }
    void aim(float yaw) {
        if(level==null || Math.abs(Mth.wrapDegrees(angle-yaw))<.2f) return;
        angle=Mth.wrapDegrees(yaw);
        setChanged();
        level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);
    }
    @Override public CompoundTag getUpdateTag() { return saveWithoutMetadata(); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        previous=yaw(1);
        angle=tag.getFloat("SightYaw");
        received=level!=null && level.isClientSide ? level.getGameTime():-1;
    }
    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putFloat("SightYaw",angle);
    }
}
