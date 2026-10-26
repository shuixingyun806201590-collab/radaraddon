package com.yourname.radaraddon.ecs2;

/** Doctrine response for one threat class. Wire codes, append only. */
public enum EcsResponse {
    IGNORE(0, "忽略"),
    GUN_ONLY(1, "只炮"),
    MISSILE_ONLY(2, "只弹"),
    MISSILE_THEN_GUN(3, "先弹后炮"),
    SALVO(4, "齐射");

    public final int code;
    public final String label;

    EcsResponse(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public boolean missiles() {
        return this == MISSILE_ONLY || this == MISSILE_THEN_GUN || this == SALVO;
    }

    public boolean guns() {
        return this == GUN_ONLY || this == MISSILE_THEN_GUN || this == SALVO;
    }

    public EcsResponse next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public static EcsResponse fromCode(int code) {
        for (EcsResponse r : values()) if (r.code == code) return r;
        return MISSILE_THEN_GUN;
    }
}
