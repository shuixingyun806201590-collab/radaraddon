package com.yourname.radaraddon.antimissile;

/**
 * RAM-1 SeaRAM fire mode, stored in the block entity NBT under {@code RamMode} (byte). A block saved before RAM-1 has no key
 * and loads as {@link #AUTO}. Codes are the NBT / menu-button values: append only. Labels (user 11-05: "自动 / ECS" read
 * the wrong way round) say who may fire it: AUTO fires on its own and an ECS station may take it over; ECS waits for a station. Pure Java (top-level for javac tests).
 */
public enum SeaRamMode {
    /** Own intercepts when no ECS station holds the lease; an ECS lease takes over. Redstone pulse also fires. */
    AUTO(0, "自主+ECS", "AUTO"),
    /** Only an ECS station fires it; with no lease it holds fire (no own intercepts). */
    ECS(1, "仅交战站", "ECS"),
    /** Only a redstone pulse fires it (nearest valid threat); ECS and own intercepts are off. */
    REDSTONE(2, "仅红石", "RS"),
    /** Never fires. */
    OFF(3, "停火", "OFF");

    public final int code;
    public final String label;
    public final String tag;

    SeaRamMode(int code, String label, String tag) {
        this.code = code;
        this.label = label;
        this.tag = tag;
    }

    public static SeaRamMode fromCode(int code) {
        for (SeaRamMode m : values()) if (m.code == code) return m;
        return AUTO;
    }
}
