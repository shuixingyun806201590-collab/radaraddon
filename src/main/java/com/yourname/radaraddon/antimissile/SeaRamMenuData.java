package com.yourname.radaraddon.antimissile;

import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.ContainerData;

/**
 * RAM-1 menu read-outs (server side), synced by the vanilla container data packet: each value is sent as a short, so every
 * slot is clamped (SeaRamControl.s16) and the ECS station is sent as an offset from the turret. Layout in SeaRamControl.D_*.
 * Read-only: set() is ignored (mode changes go through SeaRamMenu.clickMenuButton). Top-level.
 */
public final class SeaRamMenuData implements ContainerData {
    private final SeaRamBlockEntity be;

    public SeaRamMenuData(SeaRamBlockEntity be) {
        this.be = be;
    }

    @Override
    public int get(int i) {
        long now = be.getLevel() == null ? 0L : be.getLevel().getGameTime();
        BlockPos c = be.ecsConsole(), p = be.getBlockPos();
        return switch (i) {
            case SeaRamControl.D_AMMO -> be.ammo();
            case SeaRamControl.D_COOLDOWN -> be.cooldown();
            case SeaRamControl.D_YAW10 -> SeaRamControl.s16(Math.round(wrap(be.yaw()) * 10));
            case SeaRamControl.D_PITCH10 -> SeaRamControl.s16(Math.round(be.pitch() * 10));
            case SeaRamControl.D_MODE -> be.mode().code;
            case SeaRamControl.D_LEASED -> c != null ? 1 : 0;
            case SeaRamControl.D_ECS_DX -> c == null ? 0 : SeaRamControl.s16(c.getX() - p.getX());
            case SeaRamControl.D_ECS_DY -> c == null ? 0 : SeaRamControl.s16(c.getY() - p.getY());
            case SeaRamControl.D_ECS_DZ -> c == null ? 0 : SeaRamControl.s16(c.getZ() - p.getZ());
            case SeaRamControl.D_RESULT -> be.lastResult();
            case SeaRamControl.D_SHOT_AGE -> be.lastShotTick() == Long.MIN_VALUE ? -1 : SeaRamControl.s16(Math.max(0, now - be.lastShotTick()));
            case SeaRamControl.D_TGT_DIST -> SeaRamControl.s16(be.lastTargetDist());
            case SeaRamControl.D_TGT_BRG10 -> SeaRamControl.s16(Math.round(wrap(be.lastTargetYaw()) * 10));
            case SeaRamControl.D_LEASE_LEFT -> c == null ? 0 : SeaRamControl.s16(Math.max(0, be.leaseUntil() - now));
            case SeaRamControl.D_SOURCE -> be.lastSource();
            case SeaRamControl.D_POWERED -> be.redstonePowered() ? 1 : 0;
            default -> 0;
        };
    }

    private static float wrap(float deg) {
        float d = deg % 360f;
        if (d > 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    @Override
    public void set(int i, int v) {}

    @Override
    public int getCount() {
        return SeaRamControl.DATA_COUNT;
    }
}
