package com.yourname.radaraddon.client.console;

import net.minecraft.core.BlockPos;

/**
 * V 句柄 {@code {corePos, kind}}（TK-007 §3.2：只传句柄不传像素；客户端据句柄读 {@code SensorFeedCache.search(corePos)}）。
 *
 * @param corePos 视频源核心（第二期跨台时为对方核心）
 * @param kind    画面种类
 */
public record ConsoleVideoRef(BlockPos corePos, ConsoleVideoKind kind) {

    /**
     * PPI/A/B 画法内部动画态（扫迹、光点余辉、拖尾）的键：核心坐标 y + 1024。
     * 不能直接用核心坐标（墙屏若也显示这台核心会抢同一份动画态），也不能用面板坐标（一块面板可装多个 CRT）；
     * y + 1024 超出任何方块高度（含船坞），但 x/z 不变，画法里按坐标找 VS 船（船头箭头）仍落在同一船坞区块。
     */
    public static final int ANIM_Y_OFFSET = 1024;

    public ConsoleVideoRef {
        if (corePos == null || kind == null) throw new IllegalArgumentException("video ref needs core and kind");
        corePos = corePos.immutable();
    }

    public BlockPos animKey() {
        return new BlockPos(corePos.getX(), corePos.getY() + ANIM_Y_OFFSET, corePos.getZ());
    }
}
