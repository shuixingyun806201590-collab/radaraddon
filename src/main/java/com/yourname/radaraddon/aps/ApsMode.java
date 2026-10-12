package com.yourname.radaraddon.aps;

/** PAC-3 风格交战模式：关 / 半自动确认 / 全自动分配发射。 */
public enum ApsMode {
    OFF,
    SEMI,
    AUTO;

    public static ApsMode fromOrdinal(int o) {
        ApsMode[] v = values();
        if (o < 0 || o >= v.length) return OFF;
        return v[o];
    }

    public ApsMode next() {
        return switch (this) {
            case OFF -> SEMI;
            case SEMI -> AUTO;
            case AUTO -> OFF;
        };
    }

    public String label() {
        return switch (this) {
            case OFF -> "OFF";
            case SEMI -> "SEMI";
            case AUTO -> "AUTO";
        };
    }
}
