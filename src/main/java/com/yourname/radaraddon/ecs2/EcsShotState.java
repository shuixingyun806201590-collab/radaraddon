package com.yourname.radaraddon.ecs2;

/**
 * Shot outcome. HIT needs a receipt; a threat that only disappears is LOST (unconfirmed), never a kill.
 * SUPERSEDED: another weapon's receipt ended the threat first.
 */
public enum EcsShotState {
    LIVE(0, "在飞"), HIT(1, "命中"), MISS(2, "未命中"), LOST(3, "丢失待核"), SUPERSEDED(4, "他武器先毁");

    public final int code;
    public final String label;

    EcsShotState(int code, String label) {
        this.code = code;
        this.label = label;
    }
}
