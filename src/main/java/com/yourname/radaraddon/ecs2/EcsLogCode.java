package com.yourname.radaraddon.ecs2;

/** Engagement log line kinds. Wire codes, append only. */
public enum EcsLogCode {
    DETECT(0, "发现"), RECOMMEND(1, "推荐"), CONFIRMED(2, "确认"), AUTO_FIRE(3, "自动发射"),
    MANUAL_FIRE(4, "手动发射"), TIMEOUT_FIRE(5, "超时自动"), GUN_ENGAGE(6, "近防接战"), HIT(7, "命中"),
    MISS(8, "未命中"), LOST(9, "丢失待核"), VETO(10, "否决"), FIRE_FAILED(11, "发射失败"),
    MODE(12, "模式"), DOCTRINE(13, "准则"), SUPERSEDED(14, "他武器先毁");

    public final int code;
    public final String label;

    EcsLogCode(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static EcsLogCode fromCode(int code) {
        for (EcsLogCode c : values()) if (c.code == code) return c;
        return DETECT;
    }
}
