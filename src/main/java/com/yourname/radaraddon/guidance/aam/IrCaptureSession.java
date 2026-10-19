package com.yourname.radaraddon.guidance.aam;

import java.util.UUID;

/**
 * 红外捕获会话键工具。IR-R2 起会话状态在 {@link com.yourname.radaraddon.guidance.ir.IrRackSeeker}（挂架导引头），
 * 这里只保留玩家键的算法，保证 HUD/火控/红石各路用同一把钥匙。
 */
public final class IrCaptureSession {
    private IrCaptureSession() {}

    public static long playerKey(UUID id) {
        if (id == null) return 0L;
        long key = id.getMostSignificantBits() ^ id.getLeastSignificantBits();
        return key == 0L ? 1L : key;
    }
}
