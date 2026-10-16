package com.yourname.radaraddon.munition.stress;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** CSV and pair-by-id compare. Doubles go through Double.toString so a reload is bitwise for finite values. */
public final class MunitionSaveCheck {
    public static final String HEADER = "dim,id,kind,generation,px,py,pz,vx,vy,vz,elapsed,fuel,dudTicks,pendingImpact";
    private MunitionSaveCheck() {}

    public static String toCsv(List<MunitionSaveRow> rows) {
        if (rows == null) throw new IllegalArgumentException("rows");
        StringBuilder sb = new StringBuilder();
        sb.append(HEADER).append('\n');
        for (MunitionSaveRow r : rows) {
            if (r == null || r.dim() == null || r.id() == null) throw new IllegalArgumentException("row");
            if (r.dim().indexOf(',') >= 0 || r.dim().indexOf('\n') >= 0 || r.dim().indexOf('\r') >= 0)
                throw new IllegalArgumentException("dim");
            sb.append(r.dim()).append(',')
                    .append(r.id()).append(',')
                    .append(r.kind()).append(',')
                    .append(r.generation()).append(',')
                    .append(Double.toString(r.px())).append(',')
                    .append(Double.toString(r.py())).append(',')
                    .append(Double.toString(r.pz())).append(',')
                    .append(Double.toString(r.vx())).append(',')
                    .append(Double.toString(r.vy())).append(',')
                    .append(Double.toString(r.vz())).append(',')
                    .append(Double.toString(r.elapsed())).append(',')
                    .append(Double.toString(r.fuel())).append(',')
                    .append(r.dudTicks()).append(',')
                    .append(r.pendingImpact()).append('\n');
        }
        return sb.toString();
    }

    public static List<MunitionSaveRow> fromCsv(String csv) {
        if (csv == null) throw new IllegalArgumentException("csv");
        String[] lines = csv.split("\n", -1);
        int n = lines.length;
        if (n > 0 && lines[n - 1].isEmpty()) n--;
        if (n <= 0) throw new IllegalArgumentException("header");
        String header = stripCr(lines[0]);
        if (!HEADER.equals(header)) throw new IllegalArgumentException("header");
        List<MunitionSaveRow> out = new ArrayList<>();
        for (int i = 1; i < n; i++) {
            String line = stripCr(lines[i]);
            if (line.isEmpty()) continue;
            String[] p = line.split(",", -1);
            if (p.length != 14) throw new IllegalArgumentException("columns");
            out.add(new MunitionSaveRow(p[0], UUID.fromString(p[1]), Integer.parseInt(p[2]), Long.parseLong(p[3]),
                    Double.parseDouble(p[4]), Double.parseDouble(p[5]), Double.parseDouble(p[6]),
                    Double.parseDouble(p[7]), Double.parseDouble(p[8]), Double.parseDouble(p[9]),
                    Double.parseDouble(p[10]), Double.parseDouble(p[11]),
                    Integer.parseInt(p[12]), Boolean.parseBoolean(p[13])));
        }
        return List.copyOf(out);
    }

    public static MunitionSaveResult compare(List<MunitionSaveRow> before, List<MunitionSaveRow> after) {
        if (before == null || after == null) throw new IllegalArgumentException("compare");
        Map<String, List<MunitionSaveRow>> left = group(before);
        Map<String, List<MunitionSaveRow>> right = group(after);
        int duplicate = extras(left) + extras(right);
        int missing = 0, extra = 0, matched = 0, changed = 0, generationNotNewer = 0;
        Set<String> keys = new LinkedHashSet<>();
        keys.addAll(left.keySet());
        keys.addAll(right.keySet());
        for (String key : keys) {
            List<MunitionSaveRow> b = left.get(key);
            List<MunitionSaveRow> a = right.get(key);
            if (b == null) {
                extra++;
                continue;
            }
            if (a == null) {
                missing++;
                continue;
            }
            matched++;
            MunitionSaveRow x = b.get(0), y = a.get(0);
            if (x.kind() != y.kind() || !bits(x.px(), y.px()) || !bits(x.py(), y.py()) || !bits(x.pz(), y.pz())
                    || !bits(x.vx(), y.vx()) || !bits(x.vy(), y.vy()) || !bits(x.vz(), y.vz())
                    || !bits(x.elapsed(), y.elapsed()) || !bits(x.fuel(), y.fuel())
                    || x.dudTicks() != y.dudTicks() || x.pendingImpact() != y.pendingImpact())
                changed++;
            if (y.generation() <= x.generation()) generationNotNewer++;
        }
        return new MunitionSaveResult(before.size(), after.size(), matched, missing, extra, changed, generationNotNewer, duplicate);
    }

    private static Map<String, List<MunitionSaveRow>> group(List<MunitionSaveRow> rows) {
        Map<String, List<MunitionSaveRow>> map = new LinkedHashMap<>();
        for (MunitionSaveRow row : rows) {
            if (row == null || row.dim() == null || row.id() == null) throw new IllegalArgumentException("row");
            map.computeIfAbsent(row.dim() + "\n" + row.id(), k -> new ArrayList<>()).add(row);
        }
        return map;
    }

    private static int extras(Map<String, List<MunitionSaveRow>> groups) {
        int n = 0;
        for (List<MunitionSaveRow> list : groups.values()) if (list.size() > 1) n += list.size() - 1;
        return n;
    }

    private static boolean bits(double a, double b) {
        return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b);
    }

    private static String stripCr(String line) {
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }
}
