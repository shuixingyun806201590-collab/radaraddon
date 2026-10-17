package com.yourname.radaraddon.bench;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 命令行内联参数（纯类）：{@code /radar_bench run <场景> [局数] [种子] [蓝单位] [红单位]}、
 * {@code /radar_bench probe [蓝单位] [红单位]}、{@code /radar_bench duel <蓝单位> <红单位> 1v1|2v2|3v3 [局数] [种子]}。
 * 单位写法同场景文件 {@code <side>.units}：{@code 命名空间:名字*数量}，多种用 {@code ;} 连接，例如
 * {@code taov:f16*2} 或 {@code taov:f16*1;taov:mig29*1}。内联值只对这一次运行覆盖场景文件，不改资源。
 * Brigadier 的 word 参数不收 {@code : * ;}，所以单位部分走 greedyString，这里按空白切词。
 */
public final class BenchInline {
    private BenchInline() {}

    /** duel 的几何来源（EW-11 两机对两机场景）。 */
    public static final String DUEL_BASE = "s1_2v2_fighter";

    public static String[] tokens(String rest) {
        if (rest == null) return new String[0];
        String t = rest.trim();
        if (t.isEmpty()) return new String[0];
        return t.split("\\s+");
    }

    /**
     * 单位串 → 列表。unset/TBD/空 不允许（内联就是为了填上）；格式错 → IllegalArgumentException。
     */
    public static List<BenchUnitSpec> units(String raw) {
        if (raw == null) throw new IllegalArgumentException("missing units");
        String t = raw.trim();
        if (t.isEmpty() || "unset".equalsIgnoreCase(t) || "TBD".equalsIgnoreCase(t)) {
            throw new IllegalArgumentException("inline units must be filled (got '" + raw + "')");
        }
        List<BenchUnitSpec> out = new ArrayList<>();
        for (String part : t.split(";")) {
            String s = part.trim();
            if (s.isEmpty()) continue;
            int star = s.lastIndexOf('*');
            String unit = star < 0 ? s : s.substring(0, star).trim();
            int count = 1;
            if (star >= 0) {
                try {
                    count = Integer.parseInt(s.substring(star + 1).trim());
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("bad unit count: " + s);
                }
            }
            if (!validUnit(unit) || count < 1) throw new IllegalArgumentException("bad unit spec: " + s);
            out.add(new BenchUnitSpec(unit, count));
        }
        if (out.isEmpty()) throw new IllegalArgumentException("inline units empty: " + raw);
        return List.copyOf(out);
    }

    /** 单位名：非空、无空白与分隔符（命名空间:名字，由 BenchTaovSpawner.refuseReason 在开跑时再核）。 */
    public static boolean validUnit(String u) {
        if (u == null || u.isEmpty()) return false;
        for (int i = 0; i < u.length(); i++) {
            char c = u.charAt(i);
            if (Character.isWhitespace(c) || c == ';' || c == '*' || c == ',' || c == '=') return false;
        }
        return true;
    }

    /** 1v1 → 1，2v2 → 2，3v3 → 3，其它 → IllegalArgumentException。 */
    public static int perSide(String mode) {
        String m = mode == null ? "" : mode.trim().toLowerCase(Locale.ROOT);
        if (m.equals("1v1")) return 1;
        if (m.equals("2v2")) return 2;
        if (m.equals("3v3")) return 3;
        throw new IllegalArgumentException("mode must be 1v1, 2v2 or 3v3 (got '" + mode + "')");
    }

    /** run/probe 的尾部：0–2 个单位串（蓝、红）；缺的为 null（用场景文件）。 */
    public static BenchInlineUnits sides(String rest) {
        String[] t = tokens(rest);
        if (t.length > 2) throw new IllegalArgumentException("expected [blueUnits] [redUnits], got " + t.length + " words");
        List<BenchUnitSpec> blue = t.length > 0 ? units(t[0]) : null;
        List<BenchUnitSpec> red = t.length > 1 ? units(t[1]) : null;
        return new BenchInlineUnits(blue, red);
    }

    /** duel 尾部：{@code <蓝单位> <红单位> 1v1|2v2|3v3 [局数] [种子]}；单位不带 *数量（数量由模式定）。 */
    public static BenchDuelArgs duel(String rest) {
        String[] t = tokens(rest);
        if (t.length < 3 || t.length > 5) {
            throw new IllegalArgumentException("usage: duel <blueUnit> <redUnit> 1v1|2v2|3v3 [rounds] [seed]");
        }
        for (int i = 0; i < 2; i++) {
            if (t[i].indexOf('*') >= 0 || t[i].indexOf(';') >= 0 || !validUnit(t[i])) {
                throw new IllegalArgumentException("duel takes one unit name per side without *count: " + t[i]);
            }
        }
        int per = perSide(t[2]);
        Integer rounds = null;
        Long seed = null;
        if (t.length > 3) {
            try {
                rounds = Integer.valueOf(t[3]);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("bad rounds: " + t[3]);
            }
            if (rounds < 1 || rounds > 1000) throw new IllegalArgumentException("rounds must be 1..1000");
        }
        if (t.length > 4) {
            try {
                seed = Long.valueOf(t[4]);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("bad seed: " + t[4]);
            }
        }
        return new BenchDuelArgs(t[0], t[1], per, rounds, seed);
    }
}
