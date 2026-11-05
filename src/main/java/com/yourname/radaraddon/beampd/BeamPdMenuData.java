package com.yourname.radaraddon.beampd;

import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.ContainerData;

/** LZ-1 menu read-outs over the vanilla container data packet (shorts): layout BeamPdStatus.D_*. Read-only. Top-level. */
public final class BeamPdMenuData implements ContainerData {
    private final BeamPdBlockEntity be;

    public BeamPdMenuData(BeamPdBlockEntity be) { this.be = be; }

    @Override
    public int get(int i) {
        long now = be.getLevel() == null ? 0L : be.getLevel().getGameTime();
        BlockPos c = be.ecsConsole(), p = be.getBlockPos();
        return switch (i) {
            case BeamPdStatus.D_ENERGY_K -> be.energy() / 1000;
            case BeamPdStatus.D_CAP_K -> BeamPdTuning.FE_CAPACITY / 1000;
            case BeamPdStatus.D_DRAW_S -> BeamPdStatus.s16(be.drawPerSec() / 10);
            case BeamPdStatus.D_PHASE -> be.phase();
            case BeamPdStatus.D_MODE -> be.mode().code;
            case BeamPdStatus.D_MOBS -> be.mobs() ? 1 : 0;
            case BeamPdStatus.D_LEASED -> c != null ? 1 : 0;
            case BeamPdStatus.D_ECS_DX -> c == null ? 0 : BeamPdStatus.s16(c.getX() - p.getX());
            case BeamPdStatus.D_ECS_DY -> c == null ? 0 : BeamPdStatus.s16(c.getY() - p.getY());
            case BeamPdStatus.D_ECS_DZ -> c == null ? 0 : BeamPdStatus.s16(c.getZ() - p.getZ());
            case BeamPdStatus.D_LEASE_LEFT -> c == null ? 0 : BeamPdStatus.s16(Math.max(0, be.leaseUntil() - now));
            case BeamPdStatus.D_WEATHER -> (int) Math.round(be.weather() * 100);
            case BeamPdStatus.D_RESULT -> be.lastResult();
            case BeamPdStatus.D_SOURCE -> be.lastSource();
            case BeamPdStatus.D_TGT_DIST -> BeamPdStatus.s16(be.lastTargetDist());
            case BeamPdStatus.D_TGT_BRG10 -> BeamPdStatus.s16(Math.round(BeamPdTuning.wrap(be.lastTargetYaw()) * 10));
            case BeamPdStatus.D_YAW10 -> BeamPdStatus.s16(Math.round(BeamPdTuning.wrap(be.yaw()) * 10));
            case BeamPdStatus.D_PITCH10 -> BeamPdStatus.s16(Math.round(be.pitch() * 10));
            case BeamPdStatus.D_KILLS -> BeamPdStatus.s16(be.kills());
            case BeamPdStatus.D_DOSE_PCT -> be.dosePct();
            case BeamPdStatus.D_POWERED -> be.redstonePowered() ? 1 : 0;
            default -> 0;
        };
    }

    @Override
    public void set(int i, int v) {}

    @Override
    public int getCount() { return BeamPdStatus.DATA_COUNT; }
}
