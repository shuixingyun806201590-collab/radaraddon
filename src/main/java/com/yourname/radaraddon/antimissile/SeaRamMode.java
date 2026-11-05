package com.yourname.radaraddon.antimissile;

/**
 * RAM-1 SeaRAM fire mode, stored in the block entity NBT under {@code RamMode} (byte). A block saved before RAM-1 has no key
 * and loads as {@link #AUTO}. Codes are the NBT / menu-button values: append only. Pure Java (top-level for javac tests).
 */
public enum SeaRamMode {
    /** Own intercepts when no ECS station holds the lease; an ECS lease takes over. Redstone pulse also fires. */
    AUTO(0, "自动", "AUTO"),
    /** Only an ECS station fires it; with no lease it holds fire (no own intercepts). */
    ECS(1, "ECS", "ECS"),
    /** Only a redstone pulse fires it (nearest valid threat); ECS and own intercepts are off. */
    REDSTONE(2, "红石", "RS"),
    /** Never fires. */
    OFF(3, "关闭", "OFF");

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
