package com.yourname.radaraddon.guidance.aam;

/** 捕获会话键：玩家与挂架。 */
public final class IrCaptureKey {
    public final long player;
    public final long rack;

    public IrCaptureKey(long player, long rack) {
        this.player = player;
        this.rack = rack;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof IrCaptureKey k)) return false;
        return player == k.player && rack == k.rack;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(player) * 31 + Long.hashCode(rack);
    }
}
