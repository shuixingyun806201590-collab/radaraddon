package com.yourname.radaraddon.diag.hitch;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Everything the slow frames (or slow server ticks) of one session sampled: by mod, mod entry point, stack top, call tree. */
final class HitchStats {
    static final int TREE_NODES = 200_000, WORST = 12;
    int windows, nodes;
    long samples;
    double worstMs, totalMs, gcMs;
    final Map<String, Integer> byMod = new HashMap<>(), entries = new HashMap<>(), leaves = new HashMap<>();
    final HitchTrieNode root = new HitchTrieNode("");
    /** This mod's samples only, from its entry frame down: the main tree's 3 % cut hides one-frame spikes in our code. */
    final HitchTrieNode own = new HitchTrieNode("");
    long ownSamples;
    static final String OWN = "本模组 radaraddon";
    /** {ms, description} of the slowest windows. */
    final List<Object[]> worst = new ArrayList<>();

    /** One slow window: its samples, length, GC time inside it and a context line (time of day, FPS, ...). */
    void add(List<StackTraceElement[]> stacks, double ms, double gc, String context) {
        windows++;
        totalMs += ms;
        gcMs += gc;
        worstMs = Math.max(worstMs, ms);
        Map<String, Integer> local = new HashMap<>();
        Map<String, String> localEntry = new HashMap<>();
        for (StackTraceElement[] st : stacks) {
            samples++;
            String owner = HitchFrames.owner(st);
            String entry = HitchFrames.entry(st, owner);
            byMod.merge(owner, 1, Integer::sum);
            entries.merge(owner + "  " + entry, 1, Integer::sum);
            leaves.merge(st.length > 0 ? HitchFrames.name(st[0]) : "?", 1, Integer::sum);
            local.merge(owner, 1, Integer::sum);
            localEntry.putIfAbsent(owner, entry);
            if (OWN.equals(owner)) {
                ownSamples++;
                int from = st.length - 1;
                while (from > 0 && !OWN.equals(HitchFrames.modOf(st[from]))) from--;
                insert(own, st, from);
            }
            insert(root, st, st.length - 1);
        }
        StringBuilder b = new StringBuilder(String.format(Locale.ROOT, "%6.0fms  GC %4.0fms  %s", ms, gc, context));
        int n = Math.max(1, stacks.size());
        local.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(3).forEach(en ->
                b.append(String.format(Locale.ROOT, " | %s %.0f%% %s", en.getKey(), 100.0 * en.getValue() / n, localEntry.get(en.getKey()))));
        if (stacks.isEmpty()) b.append(" | 无采样（窗口短于采样间隔）");
        worst.add(new Object[]{ms, b.toString()});
        worst.sort(Comparator.comparingDouble(o -> -(double) o[0]));
        while (worst.size() > WORST) worst.remove(worst.size() - 1);
    }

    private void insert(HitchTrieNode n, StackTraceElement[] st, int from) {
        n.count++;
        for (int i = from; i >= 0; i--) {
            String key = HitchFrames.name(st[i]);
            HitchTrieNode next = n.kids.get(key);
            if (next == null) {
                if (nodes >= TREE_NODES) return;
                next = new HitchTrieNode(key);
                next.own = OWN.equals(HitchFrames.modOf(st[i]));
                n.kids.put(key, next);
                nodes++;
            }
            next.count++;
            n = next;
        }
    }

    void write(StringBuilder out, String what) {
        out.append(String.format(Locale.ROOT, "%s：%d 次，合计 %.1f s，最长 %.0f ms，其中 GC %.0f ms；采样 %d 个%n", what, windows, totalMs / 1000.0, worstMs, gcMs, samples));
        if (windows == 0) return;
        out.append("  最慢的几次：\n");
        for (Object[] w : worst) out.append("    ").append(w[1]).append('\n');
        if (samples == 0) return;
        top(out, "  按模组（谁的代码在跑，或调用了引擎/显卡）", byMod, 12);
        top(out, "  各模组入口（该模组最外层的调用）", entries, 15);
        top(out, "  栈顶热点（采样时正在执行的方法）", leaves, 12);
        out.append("  调用树（≥3%，单链压缩）：\n");
        tree(out, root, 2, Math.max(1, (int) Math.ceil(samples * .03)), new int[]{0}, samples);
        if (ownSamples > 0) {
            out.append(String.format(Locale.ROOT, "  本模组细分（%d 个采样，从入口起，≥2%%，百分比相对本模组）：%n", ownSamples));
            tree(out, own, 2, Math.max(1, (int) Math.ceil(ownSamples * .02)), new int[]{0}, ownSamples);
        }
    }

    private void top(StringBuilder out, String title, Map<String, Integer> m, int n) {
        out.append(title).append("：\n");
        m.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(n).forEach(en ->
                out.append(String.format(Locale.ROOT, "    %5.1f%%  %s%n", 100.0 * en.getValue() / samples, en.getKey())));
    }

    /**
     * First frame, last two, and the deepest frame of this mod in between: hitch 10-23 folded "CampaignRuntime.tick > … 10 层 … >
     * beforeAwaitChunk" and hid which campaign call waited for a chunk.
     */
    static String fold(List<HitchTrieNode> chain) {
        int n = chain.size();
        if (n <= 4) return String.join(" > ", chain.stream().map(x -> x.name).toList());
        int own = -1;
        for (int i = n - 3; i >= 1; i--) if (chain.get(i).own) { own = i; break; }
        String head = chain.get(0).name, tail = chain.get(n - 2).name + " > " + chain.get(n - 1).name;
        if (own < 0) return head + " > … " + (n - 3) + " 层 … > " + tail;
        return head + gap(own - 1) + chain.get(own).name + gap(n - 3 - own) + tail;
    }

    private static String gap(int hidden) { return hidden <= 0 ? " > " : " > … " + hidden + " 层 … > "; }

    /** Spark-like tree: a chain where one child carries (almost) all of its parent is printed on one line. */
    private void tree(StringBuilder out, HitchTrieNode n, int indent, int min, int[] lines, long base) {
        List<HitchTrieNode> kids = new ArrayList<>(n.kids.values());
        kids.sort((a, b) -> b.count - a.count);
        for (HitchTrieNode k : kids) {
            if (k.count < min || lines[0] >= 160) return;
            List<HitchTrieNode> chain = new ArrayList<>();
            chain.add(k);
            HitchTrieNode end = k;
            while (end.kids.size() >= 1) {
                HitchTrieNode only = end.kids.values().stream().max(Comparator.comparingInt(x -> x.count)).get();
                if (only.count < end.count * .97) break;
                chain.add(only);
                end = only;
            }
            String label = fold(chain);
            out.append(" ".repeat(indent)).append(String.format(Locale.ROOT, "%5.1f%%  %s%n", 100.0 * k.count / base, label));
            lines[0]++;
            tree(out, end, indent + 2, min, lines, base);
        }
    }
}
