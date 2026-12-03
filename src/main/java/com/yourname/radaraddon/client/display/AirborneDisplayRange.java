package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.radar.AirborneRadarProfile;

import java.util.List;

/** Local display controls; these ranges do not change the radar's RF search limit. */
public final class AirborneDisplayRange {
    public static final int DEFAULT_METERS = 8000;
    private static final List<Integer> LEGACY = List.of(2000, 4000, 8000);
    private static final List<Integer> MEDIUM = List.of(2000, 4000, 8000, 12000);
    private static final List<Integer> LONG = List.of(2000, 4000, 8000, 12000, 16000);

    private AirborneDisplayRange() {}

    public static List<Integer> steps(int profileId) {
        double cap = AirborneRadarProfile.fromId(profileId).searchCap;
        return cap >= 16000 ? LONG : cap >= 12000 ? MEDIUM : LEGACY;
    }

    public static int maximum(int profileId) {
        List<Integer> values = steps(profileId);
        return values.get(values.size() - 1);
    }

    /** Keep the old 3 km / 7 km snap thresholds for the original three settings. */
    public static int snap(double meters, int profileId) {
        if (!Double.isFinite(meters) || meters <= 1) return DEFAULT_METERS;
        int maximum = maximum(profileId);
        if (maximum >= 16000 && meters >= 14000) return 16000;
        if (maximum >= 12000 && meters >= 10000) return 12000;
        if (meters >= 7000) return 8000;
        if (meters >= 3000) return 4000;
        return 2000;
    }

    public static int cycle(double current, int profileId, int direction) {
        List<Integer> values = steps(profileId);
        int index = values.indexOf(snap(current, profileId));
        return values.get(Math.floorMod(index + Integer.signum(direction), values.size()));
    }

    /** The third compact key chooses 8 km from a near setting, then cycles the far settings. */
    public static int cycleFar(double current, int profileId) {
        int selected = snap(current, profileId);
        return selected < DEFAULT_METERS || selected >= maximum(profileId) ? DEFAULT_METERS : selected + 4000;
    }

    public static boolean farSelected(double current, int profileId) {
        return snap(current, profileId) >= DEFAULT_METERS;
    }

    public static String farLabel(double current, int profileId, boolean showCycleHint) {
        int meters = Math.max(DEFAULT_METERS, snap(current, profileId));
        return Integer.toString(meters / 1000)
                + (showCycleHint && maximum(profileId) > DEFAULT_METERS ? "+" : "");
    }

    public static String label(double current, int profileId) {
        return (snap(current, profileId) / 1000) + "KM";
    }

    public static String farTooltip(int profileId) {
        StringBuilder text = new StringBuilder(maximum(profileId) > DEFAULT_METERS
                ? "再次点击切换远程量程。" : "显示量程 8 km。");
        text.append("本型号可用档位：");
        List<Integer> values = steps(profileId);
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) text.append(" / ");
            text.append(values.get(i) / 1000);
        }
        return text.append(" km").toString();
    }
}
