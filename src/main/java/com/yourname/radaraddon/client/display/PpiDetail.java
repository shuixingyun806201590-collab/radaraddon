package com.yourname.radaraddon.client.display;

/**
 * Wall PPI LOD: farther screens drop noise / soft disks / dense ticks.
 */
public enum PpiDetail {
    HIGH,
    MED,
    LOW;

    private static volatile PpiDetail current = HIGH;
    private static volatile PpiDetail stacked = HIGH;
    private static volatile boolean gui;

    public static PpiDetail current() {
        return current;
    }

    public static void set(PpiDetail d) {
        current = d == null ? HIGH : d;
    }

    /** GUI 近距：强制 HIGH，结束时 pop */
    public static void pushGui() {
        stacked = current;
        current = HIGH;
        gui = true;
    }

    public static void pop() {
        current = stacked == null ? HIGH : stacked;
        gui = false;
    }

    /** 方块 GUI 绘制中（更大字号 / 全宽 HUD）。 */
    public static boolean isGui() {
        return gui;
    }

    public static PpiDetail fromDistSq(double distSq) {
        if (distSq < 18 * 18) return HIGH;
        if (distSq < 48 * 48) return MED;
        return LOW;
    }

    public int clampTexSize(int preferred) {
        return switch (this) {
            case HIGH -> preferred;
            case MED -> Math.min(preferred, 384);
            case LOW -> Math.min(preferred, 256);
        };
    }

    public boolean noise() {
        return this == HIGH;
    }

    public boolean softGlow() {
        return this != LOW;
    }

    public boolean azimuthTicks() {
        return this != LOW;
    }
}
