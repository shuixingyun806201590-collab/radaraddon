package com.yourname.radaraddon.client.display;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 墙屏 OPT 客户端档位：画质/CRT 全局；冻结按墙屏 master 独立。
 */
public final class OptClientSettings {

    public enum Quality {
        OFF(0, 0, "仪表"),
        LOW(480, 270, "低"),
        MED(640, 360, "中"),
        HIGH(854, 480, "高");

        public final int w, h;
        public final String zh;

        Quality(int w, int h, String zh) {
            this.w = w;
            this.h = h;
            this.zh = zh;
        }
    }

    public enum Crt {
        OFF(0f, 0f, 0f, "关"),
        LOW(0.12f, 0.08f, 0.04f, "淡"),
        MED(0.22f, 0.16f, 0.10f, "中"),
        HIGH(0.35f, 0.28f, 0.18f, "浓");

        public final float scan, vignette, noise;
        public final String zh;

        Crt(float scan, float vignette, float noise, String zh) {
            this.scan = scan;
            this.vignette = vignette;
            this.noise = noise;
            this.zh = zh;
        }
    }

    private static Quality quality = Quality.MED;
    private static Crt crt = Crt.LOW;
    private static boolean radarOverlay = true;
    private static boolean breath = true;
    private static int presetIndex;
    /** 按墙屏 master 方块冻结 */
    private static final Map<Long, Boolean> FROZEN = new ConcurrentHashMap<>();

    private OptClientSettings() {}

    public static Quality quality() { return quality; }
    public static Crt crt() { return crt; }
    public static boolean radarOverlay() { return radarOverlay; }
    public static boolean breath() { return breath; }

    public static boolean frozen(@Nullable BlockPos display) {
        if (display == null) return false;
        return Boolean.TRUE.equals(FROZEN.get(display.asLong()));
    }

    public static void setFrozen(@Nullable BlockPos display, boolean v) {
        if (display == null) return;
        if (v) FROZEN.put(display.asLong(), Boolean.TRUE);
        else FROZEN.remove(display.asLong());
    }

    public static void toggleFreeze(@Nullable BlockPos display) {
        if (display == null) return;
        boolean next = !frozen(display);
        setFrozen(display, next);
        PpiHudFlash.flashCode(next ? "HOLD" : "LIVE", next ? 0xFFFFAA44 : 0xFF3CFF9A);
    }

    public static void toggleRadarOverlay() {
        radarOverlay = !radarOverlay;
        PpiHudFlash.flashCode(radarOverlay ? "LINK ON" : "LINK OFF", 0xFF88CCFF);
    }

    public static String cycleFxPreset() {
        presetIndex = (presetIndex + 1) % 6;
        switch (presetIndex) {
            case 0 -> { quality = Quality.MED; crt = Crt.LOW; radarOverlay = true; breath = true; }
            case 1 -> { quality = Quality.HIGH; crt = Crt.MED; radarOverlay = true; breath = true; }
            case 2 -> { quality = Quality.LOW; crt = Crt.HIGH; radarOverlay = true; breath = false; }
            case 3 -> { quality = Quality.MED; crt = Crt.OFF; radarOverlay = true; breath = true; }
            case 4 -> { quality = Quality.OFF; crt = Crt.OFF; radarOverlay = false; breath = false; }
            default -> { quality = Quality.HIGH; crt = Crt.LOW; radarOverlay = false; breath = true; }
        }
        String label = "Q" + quality.zh + " CRT" + crt.zh;
        PpiHudFlash.flashCode(label, 0xFFB8FFE0);
        return label;
    }

    /** 雷达/声纳墙屏：只轮 CRT，避免把 OPT 画质打到 OFF */
    public static String cycleCrtOnly() {
        crt = switch (crt) {
            case OFF -> Crt.LOW;
            case LOW -> Crt.MED;
            case MED -> Crt.HIGH;
            case HIGH -> Crt.OFF;
        };
        String label = "CRT " + crt.zh;
        PpiHudFlash.flashCode(label, 0xFFB8FFE0);
        return label;
    }

    public static int feedW(boolean hardPipe) {
        if (quality == Quality.OFF) return hardPipe ? 320 : 384;
        int w = quality.w;
        return hardPipe ? Math.min(w, 640) : w;
    }

    public static int feedH(boolean hardPipe) {
        if (quality == Quality.OFF) return hardPipe ? 180 : 216;
        int h = quality.h;
        return hardPipe ? Math.min(h, 360) : h;
    }

    public static String fxShortLabel() {
        if (quality == Quality.OFF) return "仪表";
        return quality.zh + crt.zh.charAt(0);
    }

    public static float breathMul(long nowMs) {
        if (!breath) return 1f;
        float t = (nowMs % 4200L) / 4200f;
        return 1f + 0.012f * Mth.sin(t * ((float) Math.PI * 2f));
    }
}
