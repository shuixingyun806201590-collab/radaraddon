package com.yourname.radaraddon.ecs2;

/** Why a track got no new shot this scan. Wire codes, append only. */
public enum EcsRejectReason {
    NONE(0, ""),
    STALE(1, "观测过期"),
    FRIENDLY(2, "友方/非威胁"),
    DOCTRINE_IGNORE(3, "准则：忽略"),
    HOLD(4, "禁射"),
    NOT_INBOUND(5, "不指向防区"),
    OUT_OF_ZONE(6, "未进防区"),
    TOO_CLOSE(7, "小于最小射程"),
    NO_AMMO(8, "无可用弹"),
    RESERVE(9, "保留自卫弹"),
    COOLDOWN(10, "发射器冷却/开盖"),
    NO_SHOOTER(11, "无对应武器"),
    INCOMPATIBLE(12, "武器打不了此类"),
    WAIT_RESULT(13, "射-看-射：等结果"),
    BUDGET(14, "本拍预算已满"),
    PENDING(15, "等待确认"),
    MANUAL(16, "手动模式"),
    OBSERVE(17, "仅观察"),
    OTHER_STATION(18, "他台已在打"),
    SHOTS_DONE(19, "拦截机会已用完"),
    FIRE_FAILED(20, "发射失败"),
    REJECTED(21, "操作员否决"),
    NO_RADAR(22, "无有效雷达"),
    GUN_LAYER(23, "交近防炮");

    public final int code;
    public final String label;

    EcsRejectReason(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static EcsRejectReason fromCode(int code) {
        for (EcsRejectReason r : values()) if (r.code == code) return r;
        return NONE;
    }
}
