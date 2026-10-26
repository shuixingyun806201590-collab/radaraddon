package com.yourname.radaraddon.ecs2;

/**
 * ECS threat class. Top-level enum (EventBus / network / screen boundary); codes are wire values, append only.
 * Base value is the doctrine-neutral danger before range/TTI terms.
 */
public enum EcsThreatClass {
    ANTI_SHIP(0, "反舰", "ASM", 90),
    CRUISE(1, "巡航", "CM", 80),
    AIR_TO_GROUND(2, "空地", "AGM", 65),
    GUIDED_BOMB(3, "制导炸弹", "PGM", 55),
    SHELL(4, "炮弹", "SHELL", 30),
    DRONE(5, "无人机", "UAV", 35),
    AIRCRAFT(6, "飞机", "AIR", 50),
    FRIENDLY(7, "友方/非威胁", "FRD", 0);

    public static final int COUNT = 8;
    public final int code;
    public final String label;
    public final String tag;
    public final int baseValue;

    EcsThreatClass(int code, String label, String tag, int baseValue) {
        this.code = code;
        this.label = label;
        this.tag = tag;
        this.baseValue = baseValue;
    }

    public static EcsThreatClass fromCode(int code) {
        for (EcsThreatClass c : values()) if (c.code == code) return c;
        return ANTI_SHIP;
    }

    /** Track type tag back to a class (old tags MSL/PGM/CM/AGM/SHELL still map). */
    public static EcsThreatClass fromTag(String tag) {
        if (tag == null) return ANTI_SHIP;
        for (EcsThreatClass c : values()) if (c.tag.equals(tag)) return c;
        return ANTI_SHIP;
    }

    /** VS platforms (aircraft/drones) are ship ids, not projectile entities. */
    public boolean platform() {
        return this == DRONE || this == AIRCRAFT;
    }

    public boolean munition() {
        return !platform() && this != FRIENDLY;
    }
}
