package com.yourname.radaraddon.campaign.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Minimal SVG path subset (absolute M L H V C Q T Z) flattened to polylines in icon units; parsed once and cached. */
public final class ThreatPath {
    private static final Pattern TOKEN = Pattern.compile("[MLHVCQTZ]|-?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?");
    private static final Map<String, ThreatPath> CACHE = new HashMap<>();
    public final List<double[]> parts = new ArrayList<>();
    public final List<Boolean> closed = new ArrayList<>();

    private ThreatPath() {}

    public static ThreatPath of(String d) {
        return CACHE.computeIfAbsent(d, ThreatPath::parse);
    }

    private static ThreatPath parse(String d) {
        ThreatPath p = new ThreatPath();
        List<String> tok = new ArrayList<>();
        Matcher m = TOKEN.matcher(d);
        while (m.find()) tok.add(m.group());
        List<Double> cur = new ArrayList<>();
        double x = 0, y = 0, sx = 0, sy = 0, qx = 0, qy = 0;
        char cmd = 'M', prev = 0;
        int i = 0;
        while (i < tok.size()) {
            String t = tok.get(i);
            if (Character.isLetter(t.charAt(0))) { cmd = t.charAt(0); i++; if (cmd != 'Z') continue; }
            switch (cmd) {
                case 'M' -> {
                    flush(p, cur, false);
                    x = num(tok, i++); y = num(tok, i++); sx = x; sy = y; add(cur, x, y);
                    cmd = 'L';
                }
                case 'L' -> { x = num(tok, i++); y = num(tok, i++); add(cur, x, y); }
                case 'H' -> { x = num(tok, i++); add(cur, x, y); }
                case 'V' -> { y = num(tok, i++); add(cur, x, y); }
                case 'C' -> {
                    double x1 = num(tok, i++), y1 = num(tok, i++), x2 = num(tok, i++), y2 = num(tok, i++), ex = num(tok, i++), ey = num(tok, i++);
                    for (int s = 1; s <= 10; s++) {
                        double u = s / 10.0, v = 1 - u;
                        add(cur, v * v * v * x + 3 * v * v * u * x1 + 3 * v * u * u * x2 + u * u * u * ex,
                                v * v * v * y + 3 * v * v * u * y1 + 3 * v * u * u * y2 + u * u * u * ey);
                    }
                    x = ex; y = ey;
                }
                case 'Q', 'T' -> {
                    double cx, cy;
                    if (cmd == 'Q') { cx = num(tok, i++); cy = num(tok, i++); }
                    else if (prev == 'Q' || prev == 'T') { cx = 2 * x - qx; cy = 2 * y - qy; }
                    else { cx = x; cy = y; }
                    double ex = num(tok, i++), ey = num(tok, i++);
                    for (int s = 1; s <= 8; s++) {
                        double u = s / 8.0, v = 1 - u;
                        add(cur, v * v * x + 2 * v * u * cx + u * u * ex, v * v * y + 2 * v * u * cy + u * u * ey);
                    }
                    qx = cx; qy = cy; x = ex; y = ey;
                }
                case 'Z' -> { flush(p, cur, true); x = sx; y = sy; cmd = 'L'; }  // stray numbers after Z continue as lineto
                default -> i++;
            }
            prev = cmd;
        }
        flush(p, cur, false);
        return p;
    }

    private static double num(List<String> tok, int i) {
        return i < tok.size() && !Character.isLetter(tok.get(i).charAt(0)) ? Double.parseDouble(tok.get(i)) : 0;
    }

    private static void add(List<Double> cur, double x, double y) { cur.add(x); cur.add(y); }

    private static void flush(ThreatPath p, List<Double> cur, boolean closed) {
        if (cur.size() >= 4) {
            double[] a = new double[cur.size()];
            for (int k = 0; k < a.length; k++) a[k] = cur.get(k);
            p.parts.add(a);
            p.closed.add(closed);
        }
        cur.clear();
    }
}
