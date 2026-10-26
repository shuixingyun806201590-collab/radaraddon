package com.yourname.radaraddon.ecs2;

/** Controlled weapon families. Wire codes and doctrine mask bits, append only. */
public enum EcsShooterKind {
    VLS(0, "垂发反导", "VLS"),
    FLEET_SAM(1, "舰队防空", "SAM"),
    CIWS(2, "近防炮", "CIWS"),
    RCWS(3, "遥控武器站", "RCWS");

    public final int code;
    public final String label;
    public final String tag;

    EcsShooterKind(int code, String label, String tag) {
        this.code = code;
        this.label = label;
        this.tag = tag;
    }

    public int bit() {
        return 1 << code;
    }

    public boolean missile() {
        return this == VLS || this == FLEET_SAM;
    }

    public static EcsShooterKind fromCode(int code) {
        for (EcsShooterKind k : values()) if (k.code == code) return k;
        return VLS;
    }
}
