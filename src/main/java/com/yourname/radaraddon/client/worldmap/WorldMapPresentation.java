package com.yourname.radaraddon.client.worldmap;

import java.util.Locale;

/** Shared labels and ruler sizes; no world access or graphics state. */
public final class WorldMapPresentation {
    private WorldMapPresentation() {}

    public static double rulerMeters(double pixelsPerBlock, double maxPixels) {
        if (!Double.isFinite(pixelsPerBlock) || pixelsPerBlock <= 0 || maxPixels < 1) return 0;
        double target = maxPixels / pixelsPerBlock;
        double magnitude = Math.pow(10, Math.floor(Math.log10(target)));
        double units = target / magnitude;
        return (units >= 5 ? 5 : units >= 2 ? 2 : 1) * magnitude;
    }

    public static String distance(double meters) {
        if (meters >= 1000) return number(meters / 1000) + " km";
        return number(meters) + " m";
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, value == Math.rint(value) ? "%.0f" : "%.1f", value);
    }

    public static String source(int quality) {
        return switch (quality) {
            case 4 -> "实测";
            case 3 -> "远景";
            case 2 -> "预测";
            case 1 -> "历史";
            default -> "未知";
        };
    }

    public static String elevation(int height, boolean known, int quality) {
        return known ? "地高 " + height + " m · " + source(quality) : "地高未知";
    }
}
