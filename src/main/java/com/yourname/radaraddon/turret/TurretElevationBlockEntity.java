package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Real retained controller, so inventory and child assembly retain the established turntable save path. */
public final class TurretElevationBlockEntity extends OrdinanceTelBlockEntity {
    public TurretElevationBlockEntity(BlockPos p, BlockState s) { super(TurretRegistry.ELEVATION_BE.get(),p,s); }
    @Override public boolean kineticDrive() { return false; }
    @Override public void requestAssembleToggle() { if (TurretFrames.ringAt(level, worldPosition) == null) super.requestAssembleToggle(); }
    @Override public void onNeighborSignal(int signal) { if (TurretFrames.ringAt(level, worldPosition) == null) super.onNeighborSignal(signal); }
    @Override public void tick() {
        super.tick();
        if (level == null) return;
        var ring = TurretFrames.ringAt(level, worldPosition);
        if (ring != null && ring.stowing() && Math.abs(targetAngle()) > 0.001f) setTargetAngle(0);
    }
}
