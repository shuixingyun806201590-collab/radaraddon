package com.yourname.radaraddon.client.screen;

import net.minecraft.core.BlockPos;

/**
 * 全屏 GPS 图挂架芯片点击区。独立顶层类，避免 {@code WorldMapScreen} 内部 record 在 Forge
 * ModuleClassLoader 下 CNF。
 */
public final class WorldMapPylonChip {

    public final int x0;
    public final int y0;
    public final int x1;
    public final int y1;
    public final BlockPos rack;

    public WorldMapPylonChip(int x0, int y0, int x1, int y1, BlockPos rack) {
        this.x0 = x0;
        this.y0 = y0;
        this.x1 = x1;
        this.y1 = y1;
        this.rack = rack;
    }
}
