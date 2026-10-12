package com.yourname.radaraddon.display;

import net.minecraft.util.StringRepresentable;

/**
 * 墙屏显示模式。AUTO 根据绑定源方块类型推断。
 */
public enum SensorDisplayMode implements StringRepresentable {
    AUTO("auto"),
    SEARCH("search"),
    SONAR("sonar"),
    TRACKING("tracking"),
    AIRBORNE("airborne"),
    SPLIT("split"),
    /** 潜望镜光学直播 */
    PERISCOPE("periscope"),
    /** 垂发指示器卫星俯视（Y+200 feed） */
    DESIGNATOR_SAT("designator_sat"),
    /** 导弹跟飞实景（墙屏） */
    MISSILE_CHASE("missile_chase"),
    /** 综合威胁板：搜索/声纳/火控/标定一览 */
    THREAT("threat"),
    /** 机载激光瞄准吊舱状态/画面 */
    LASER_POD("laser_pod"),
    /** 飞艇中央总线：动力 / 前进 / 转向 */
    HELM("helm");

    private final String name;

    SensorDisplayMode(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    public static SensorDisplayMode fromString(String s) {
        if (s == null || s.isEmpty()) return AUTO;
        for (SensorDisplayMode m : values()) {
            if (m.name.equalsIgnoreCase(s) || m.name().equalsIgnoreCase(s)) return m;
        }
        return AUTO;
    }

    public SensorDisplayMode next() {
        SensorDisplayMode[] all = values();
        return all[(ordinal() + 1) % all.length];
    }
}
