package com.yourname.radaraddon;

public enum GuidanceMode {
    /** 真比例导引（视线角速度 × N） */
    PROPORTIONAL,
    /** 增广比例导引（PN + 目标加速度补偿） */
    APN,
    /** 纯追踪（朝当前落点） */
    PURSUIT;

    public static GuidanceMode fromString(String s) {
        if (s == null || s.isEmpty()) return PROPORTIONAL;
        try {
            return valueOf(s.trim().toUpperCase());
        } catch (Exception e) {
            return PROPORTIONAL;
        }
    }

    public GuidanceMode next() {
        return switch (this) {
            case PROPORTIONAL -> APN;
            case APN -> PURSUIT;
            case PURSUIT -> PROPORTIONAL;
        };
    }

    /** 火控短标签 */
    public String shortLabel() {
        return switch (this) {
            case PROPORTIONAL -> "PN";
            case APN -> "APN";
            case PURSUIT -> "PUR";
        };
    }

    /** 机载火控中文 */
    public String longLabel() {
        return switch (this) {
            case PROPORTIONAL -> "比例导引";
            case APN -> "增广比例";
            case PURSUIT -> "追踪导引";
        };
    }

    public boolean usesProNav() {
        return this == PROPORTIONAL || this == APN;
    }
}
