package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.crew.CrewSeatBlockEntity;
import com.yourname.radaraddon.crew.CrewSeatIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Commander seat BE. Supports both player sessions and CrewMember boarding/relocation across VS assembly. */
public final class TankSeatBlockEntity extends BlockEntity {
    private CompoundTag tuning = new CompoundTag();
    private UUID seatId = UUID.randomUUID();
    @Nullable private UUID resv;
    private long resvUntil;
    private boolean indexed;

    public TankSeatBlockEntity(BlockPos pos,BlockState state) {
        super(TankContent.SEAT_BE.get(),pos,state);
    }
    CompoundTag tuning() { return tuning; }

    public UUID seatId() { return seatId; }
    @Nullable public UUID reservedBy() { return resv; }
    public long reservedUntil() { return resvUntil; }
    public void reserve(@Nullable UUID who, long until) {
        resv = who;
        resvUntil = who == null ? 0 : until;
        setChanged();
    }

    @Override public void load(CompoundTag tag) {
        boolean wasIndexed = indexed;
        if (wasIndexed) unindex();
        super.load(tag);
        tuning=tag.getCompound("Drive").copy();
        if (tag.hasUUID(CrewSeatBlockEntity.K_ID)) seatId = tag.getUUID(CrewSeatBlockEntity.K_ID);
        resv = tag.hasUUID(CrewSeatBlockEntity.K_RESV) ? tag.getUUID(CrewSeatBlockEntity.K_RESV) : null;
        resvUntil = tag.getLong(CrewSeatBlockEntity.K_RESV_UNTIL);
        if (wasIndexed && level instanceof ServerLevel sl) {
            CrewSeatIndex.add(seatId, sl.dimension(), worldPosition);
            indexed = true;
        }
    }
    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if(!tuning.isEmpty()) tag.put("Drive",tuning.copy());
        tag.putUUID(CrewSeatBlockEntity.K_ID, seatId);
        if (resv != null) {
            tag.putUUID(CrewSeatBlockEntity.K_RESV, resv);
            tag.putLong(CrewSeatBlockEntity.K_RESV_UNTIL, resvUntil);
        }
    }
    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl) {
            CrewSeatIndex.add(seatId, sl.dimension(), worldPosition);
            indexed = true;
            if (com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(sl)
                    && getBlockState().getValue(TankCommandSeatBlock.POWERED)
                    && !TankSeatSessions.occupied(sl,worldPosition)) powered(false);
        }
    }
    @Override public void setRemoved() {
        unindex();
        super.setRemoved();
    }
    @Override public void onChunkUnloaded() {
        unindex();
        super.onChunkUnloaded();
    }
    private void unindex() {
        if (indexed && level instanceof ServerLevel sl) CrewSeatIndex.remove(seatId, sl.dimension(), worldPosition);
        indexed = false;
    }

    public void powered(boolean on) {
        BlockState state=getBlockState();
        if(level==null || isRemoved() || state.getValue(TankCommandSeatBlock.POWERED)==on) return;
        BlockState changed=state.setValue(TankCommandSeatBlock.POWERED,on);
        level.setBlock(worldPosition,changed,2);
        var ring=com.yourname.radaraddon.turret.TurretFrames.ringAt(level,worldPosition);
        if(ring!=null) ring.refreshStandIn(worldPosition,changed.setValue(com.yourname.radaraddon.turret.TurretRegistry.CARRIED,false));
    }
}
