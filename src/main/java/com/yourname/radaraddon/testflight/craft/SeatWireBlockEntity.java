package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlockEntities;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Seat-local bindings travel with the vehicle. No per-seat block ticker. */
public final class SeatWireBlockEntity extends BlockEntity {
    private final SeatWireState state=new SeatWireState();

    public SeatWireBlockEntity(BlockPos pos, BlockState block) {
        super(MianbaosModernwarfareModBlockEntities.FLIGHT_WIRE_SEAT.get(),pos,block);
    }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        state.layout().save(tag);
        tag.putInt("Latched",state.latched());
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        state.restore(SeatWireLayout.load(tag),tag.getInt("Latched"));
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel && VsPhysics.isLiveLevel(level) && state.layout().bound()!=0)
            publish(state.layout().bound());
    }

    // Source-connected event from MixinDriveByWireConnect. Replay only high outputs, once per new sink.
    @Override public boolean triggerEvent(int id,int data) {
        if (id!=1 || !(level instanceof ServerLevel) || !VsPhysics.isLiveLevel(level)) return super.triggerEvent(id,data);
        publish(state.signals());
        return true;
    }

    @Override public void setRemoved() {
        if (level instanceof ServerLevel) SeatWireServer.detached(this);
        super.setRemoved();
    }

    @Override public void onChunkUnloaded() {
        if (level instanceof ServerLevel) SeatWireServer.detached(this);
        super.onChunkUnloaded();
    }

    SeatWireLayout layout() { return state.layout(); }
    int signals() { return state.signals(); }

    void configure(SeatWireLayout layout) {
        publish(state.configure(layout));
        setChanged();
    }

    void input(int down) {
        int changed=state.input(down);
        if (changed==0) return;
        if ((changed & layout().toggleMask())!=0) setChanged();
        publish(changed);
        SeatWireServer.indicators(this);
    }

    private void publish(int changed) {
        for (int i=0;i<4;i++) if ((changed & (1<<i))!=0)
            DriveByWireSeatCompat.signal(level,worldPosition,i,(signals() & (1<<i))!=0);
    }
}
