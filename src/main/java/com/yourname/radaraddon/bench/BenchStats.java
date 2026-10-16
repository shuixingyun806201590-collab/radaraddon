package com.yourname.radaraddon.bench;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class BenchStats {
    private BenchStats() {}

    public static Map<String, String> summarize(List<String[]> rows, String[] header) {
        Map<String, String> out = new HashMap<>();
        if (rows == null || header == null) return out;
        int reasonIdx = index(header, "endReason");
        int used = 0;
        Map<Integer, List<Double>> cols = new HashMap<>();
        for (int i = 0; i < header.length; i++) cols.put(i, new ArrayList<>());
        for (String[] row : rows) {
            if (row == null || row.length != header.length) continue;
            if (reasonIdx >= 0) {
                String r = row[reasonIdx];
                if (r != null && r.startsWith("ABORT")) continue;
            }
            used++;
            for (int i = 0; i < header.length; i++) {
                Double n = parseNum(row[i]);
                if (n != null) cols.get(i).add(n);
            }
        }
        out.put("n", Integer.toString(used));
        for (int i = 0; i < header.length; i++) {
            List<Double> vals = cols.get(i);
            if (vals.isEmpty()) continue;
            String name = header[i];
            out.put(name + ".mean", fmt(mean(vals)));
            out.put(name + ".stddev", fmt(stddev(vals)));
            out.put(name + ".n", Integer.toString(vals.size()));
        }
        return out;
    }

    static double mean(List<Double> vals) {
        double s = 0;
        for (double v : vals) s += v;
        return s / vals.size();
    }

    static double stddev(List<Double> vals) {
        if (vals.size() < 2) return 0;
        double m = mean(vals);
        double s = 0;
        for (double v : vals) {
            double d = v - m;
            s += d * d;
        }
        return Math.sqrt(s / (vals.size() - 1));
    }

    private static int index(String[] header, String name) {
        for (int i = 0; i < header.length; i++) if (name.equals(header[i])) return i;
        return -1;
    }

    private static Double parseNum(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.6f", v);
    }
}
