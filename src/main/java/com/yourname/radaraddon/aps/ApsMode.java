package com.yourname.radaraddon.aps;

/**
 * ECS 交战模式：仅观察 / 半自动（推荐+确认）/ 全自动 / 手动（只打操作员点名的目标）。
 * 序号存 NBT "apsMode" 并上线，只能追加（ECS-2 追加 MANUAL=3）。
 */
public enum ApsMode {
    OFF,
    SEMI,
    AUTO,
    MANUAL;

    public static ApsMode fromOrdinal(int o) {
        ApsMode[] v = values();
        if (o < 0 || o >= v.length) return OFF;
        return v[o];
    }

    public ApsMode next() {
        return switch (this) {
            case OFF -> SEMI;
            case SEMI -> AUTO;
            case AUTO -> MANUAL;
            case MANUAL -> OFF;
        };
    }

    public String label() {
        return switch (this) {
            case OFF -> "OFF";
            case SEMI -> "SEMI";
            case AUTO -> "AUTO";
            case MANUAL -> "MAN";
        };
    }
}
