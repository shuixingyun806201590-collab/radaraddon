package com.yourname.radaraddon.radio;

import net.minecraft.core.BlockPos;

import java.util.UUID;

/** 电台会话：玩家 ↔ 频率 / 墙屏 / PTT。 */
public final class RadioSession {
    public final UUID playerId;
    public BlockPos displayPos;
    public int freq = 1;
    /** 墙屏 RADIO 窗在听 */
    public boolean wallListen;
    /** CRT 电报台打开 */
    public boolean crtOpen;
    public boolean ptt;
    public long lastKeyClickMs;
    public long lastTxMs;
    public long lastTuneSfxMs;
    public long pttReleaseAtMs;

    public RadioSession(UUID playerId, BlockPos displayPos) {
        this.playerId = playerId;
        this.displayPos = displayPos.immutable();
    }

    public boolean listening() {
        return wallListen || crtOpen;
    }
}
