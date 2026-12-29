package com.yourname.radaraddon.guidance.aam;

/** 捕获会话键：玩家、挂架与当前弹种。换弹后不能继承旧弹的锁定结果。 */
public final class IrCaptureKey {
    public final long player;
    public final long rack;
    private final int rackKind;

    public IrCaptureKey(long player, long rack) {
        this(player, rack, 0);
    }

    public IrCaptureKey(long player, long rack, int rackKind) {
        this.rackKind = rackKind;
        this.player = player;
        this.rack = rack;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof IrCaptureKey k)) return false;
        return player == k.player && rack == k.rack && rackKind == k.rackKind;
    }

    @Override
    public int hashCode() {
        return (Long.hashCode(player) * 31 + Long.hashCode(rack)) * 31 + rackKind;
    }
}
