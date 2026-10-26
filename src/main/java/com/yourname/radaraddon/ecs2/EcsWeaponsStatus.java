package com.yourname.radaraddon.ecs2;

/**
 * Weapons control status. FREE: any authorised threat in a zone; TIGHT: only threats whose measured
 * track points at the protected area; HOLD: no ECS shot and the CIWS is held as well.
 */
public enum EcsWeaponsStatus {
    FREE(0, "武器自由"),
    TIGHT(1, "武器限制"),
    HOLD(2, "禁射");

    public final int code;
    public final String label;

    EcsWeaponsStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public EcsWeaponsStatus next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public static EcsWeaponsStatus fromCode(int code) {
        for (EcsWeaponsStatus s : values()) if (s.code == code) return s;
        return TIGHT;
    }
}
