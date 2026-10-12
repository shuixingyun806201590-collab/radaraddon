package com.yourname.radaraddon.carrier;

/** 指挥台作战模式（UI 状态 + 操作语义） */
public enum CarrierCommandMode {
    STANDBY(0, "待命"),
    LAUNCH(1, "起飞"),
    PATROL(2, "巡逻"),
    STRIKE(3, "出击"),
    RECALL(4, "召回");

    public final int id;
    public final String label;

    CarrierCommandMode(int id, String label) {
        this.id = id;
        this.label = label;
    }

    public static CarrierCommandMode byId(int id) {
        for (CarrierCommandMode m : values()) {
            if (m.id == id) return m;
        }
        return STANDBY;
    }
}
