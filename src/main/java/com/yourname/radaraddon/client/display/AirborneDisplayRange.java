package com.yourname.radaraddon.client.display;

import java.util.ArrayList;
import java.util.List;

/** Local display scaling only. Choosing a large scale never queries or loads the world. */
public final class AirborneDisplayRange {
    public static final int DEFAULT_METERS = 8000;
    private static final List<Integer> BASE = List.of(2000, 4000, 8000, 10000, 20000, 40000);
    private static final List<List<Integer>> SCALES = buildScales();

    private AirborneDisplayRange() {}

    private static List<List<Integer>> buildScales() {
        List<List<Integer>> scales = new ArrayList<>();
        List<Integer> values = new ArrayList<>(BASE);
        scales.add(BASE);
        int last = values.get(values.size() - 1);
        while (last < Integer.MAX_VALUE) {
            // The final bound is integer representation, not a radar capability or query-radius gate.
            last = last > Integer.MAX_VALUE / 2 ? Integer.MAX_VALUE : last * 2;
            values.add(last);
            scales.add(List.copyOf(values));
        }
        return List.copyOf(scales);
    }

    /** Query-window or already-received observation extent; it is not a guaranteed detection radius. */
    public static List<Integer> steps(double extentMeters) {
        double wanted = finiteExtent(extentMeters);
        for (List<Integer> values : SCALES) {
            if (values.get(values.size() - 1) >= wanted) return values;
        }
        return SCALES.get(SCALES.size() - 1);
    }

    private static double finiteExtent(double extentMeters) {
        return Double.isFinite(extentMeters) ? Math.max(0.0, extentMeters) : 0.0;
    }

    public static int maximum(double extentMeters) {
        List<Integer> values = steps(extentMeters);
        return values.get(values.size() - 1);
    }

    /** Preserve the old near controls; larger legacy scales round outward instead of clipping contacts. */
    public static int snap(double meters, double extentMeters) {
        if (!Double.isFinite(meters) || meters <= 1) return DEFAULT_METERS;
        if (meters < 3000) return 2000;
        if (meters < 7000) return 4000;
        if (meters <= 8000) return 8000;
        for (int value : steps(Math.max(meters, finiteExtent(extentMeters)))) if (value >= meters) return value;
        return Integer.MAX_VALUE;
    }

    public static int cycle(double current, double extentMeters, int direction) {
        int selected = snap(current, extentMeters);
        List<Integer> values = steps(Math.max(selected, finiteExtent(extentMeters)));
        int index = values.indexOf(selected);
        return values.get(Math.floorMod(index + Integer.signum(direction), values.size()));
    }

    /** The third compact key chooses 8 km from a near setting, then cycles the far settings. */
    public static int cycleFar(double current, double extentMeters) {
        int selected = snap(current, extentMeters);
        if (selected < DEFAULT_METERS) return DEFAULT_METERS;
        List<Integer> values = steps(Math.max(selected, finiteExtent(extentMeters)));
        int next = values.indexOf(selected) + 1;
        return next >= values.size() ? DEFAULT_METERS : values.get(next);
    }

    public static boolean farSelected(double current, double extentMeters) {
        return snap(current, extentMeters) >= DEFAULT_METERS;
    }

    public static String farLabel(double current, double extentMeters, boolean showCycleHint) {
        int meters = Math.max(DEFAULT_METERS, snap(current, extentMeters));
        return Integer.toString(meters / 1000) + (showCycleHint ? "+" : "");
    }

    public static String label(double current, double extentMeters) {
        return (snap(current, extentMeters) / 1000) + "KM";
    }

    public static String farTooltip(double extentMeters) {
        StringBuilder text = new StringBuilder("再次点击切换远程显示量程。当前档位：");
        List<Integer> values = steps(extentMeters);
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) text.append(" / ");
            text.append(values.get(i) / 1000);
        }
        return text.append(" km。仅改变显示缩放，不代表保证探测距离。").toString();
    }
}
