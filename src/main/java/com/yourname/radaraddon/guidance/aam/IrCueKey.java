package com.yourname.radaraddon.guidance.aam;

/** 玩家与提示舰的配对键。独立顶层类。 */
public final class IrCueKey {

    public final long player;
    public final long ship;

    public IrCueKey(long player, long ship) {
        this.player = player;
        this.ship = ship;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof IrCueKey key)) return false;
        return player == key.player && ship == key.ship;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(player) * 31 + Long.hashCode(ship);
    }
}
