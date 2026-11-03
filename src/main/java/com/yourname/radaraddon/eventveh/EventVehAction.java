package com.yourname.radaraddon.eventveh;

/**
 * PL-010 C2S 动作编号（radaraddon:event 协议 1）。改编号或语义须升协议。
 * 顶层枚举。
 */
public enum EventVehAction {
    REQUEST_STATE(0, false),
    OPEN_PANEL(1, false),
    SUMMON(2, false),
    RECALL(3, false),
    CAPTURE(10, true),
    RENAME(11, true),
    DELETE(12, true),
    BIND(13, true),
    UNBIND(14, true),
    SET_ZONE_HERE(15, true),
    CLEAR_ZONE(16, true),
    SET_ANCHOR(17, true),
    CLEAR_ANCHOR(18, true),
    SET_ENABLED(20, true),
    SET_NON_OP(21, true),
    SET_CAPTURE_MODE(22, true),
    SET_PVP_ONLY(23, true),
    SET_KEEP_ITEMS(24, true),
    SET_COOLDOWN(25, true),
    CLEAR_ALL_LIVE(26, true);

    public final int id;
    /** 只有 OP 能发。 */
    public final boolean opOnly;

    EventVehAction(int id, boolean opOnly) {
        this.id = id;
        this.opOnly = opOnly;
    }

    /** 越界/未知返回 null，处理端直接丢弃。 */
    public static EventVehAction fromId(int id) {
        for (EventVehAction a : values()) if (a.id == id) return a;
        return null;
    }
}
