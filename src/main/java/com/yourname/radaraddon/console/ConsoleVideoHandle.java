package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * V 信号句柄 {@code {sourcePos, kind}}（TK-007 §3.2；不传像素，不变量 8）。第一期不跨台：源 = CRT 所在面板的核心。
 * 给 D4：{@link #of} 返回 null → 画"无视频"；否则 {@code SensorFeedCache.search(corePos)} + kind 选画法。
 */
public record ConsoleVideoHandle(BlockPos corePos, int kind) {

    public boolean ppi() {
        return kind == ConsoleCorePorts.VIDEO_PPI;
    }

    public boolean aScope() {
        return kind == ConsoleCorePorts.VIDEO_A;
    }

    public boolean bScope() {
        return kind == ConsoleCorePorts.VIDEO_B;
    }

    /** CRT 部件当前接到的视频；未接线 / 面板未通电 → null。 */
    @Nullable
    public static ConsoleVideoHandle of(ConsolePanelBlockEntity panel, ConsolePart crt) {
        if (panel == null || crt == null || !crt.type.isCrt()) return null;
        BlockPos core = panel.corePos();
        int kind = crt.state.getByte("Video");
        if (core == null || kind <= ConsoleCorePorts.VIDEO_NONE || kind > ConsoleCorePorts.VIDEO_FC) return null;
        return new ConsoleVideoHandle(core, kind);
    }
}
