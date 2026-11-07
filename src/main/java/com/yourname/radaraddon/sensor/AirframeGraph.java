package com.yourname.radaraddon.sensor;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 机体连通图：主船与伺服 / 铰接 / 滑块 / 物理轴承带出的附属船之间的连接边。
 * 襟翼、舵面、起落架是不同 ship id，本机排除只认主船 id 时会被自己的雷达当成目标。
 * 纯 Java，无 MC 类型。
 */
public final class AirframeGraph {
    public static final long[] NONE = new long[0];
    /** 一架飞机的附属船不会上百；防御异常连接把全服船串成一团。 */
    public static final int MAX_MEMBERS = 64;

    private final Map<Long, Set<Long>> adj = new HashMap<>();
    private final Set<Long> companions = new LinkedHashSet<>();

    public void link(long a, long b) {
        if (a <= 0L || b <= 0L || a == b) return;
        adj.computeIfAbsent(a, k -> new LinkedHashSet<>()).add(b);
        adj.computeIfAbsent(b, k -> new LinkedHashSet<>()).add(a);
        companions.add(b);
    }

    public boolean isEmpty() {
        return adj.isEmpty();
    }

    /** Edges are supplied as controller hull → companion hull. In a normal tree
     * the unique root is the actual parent even if an older flap has a smaller VS ID. */
    public long representative(long shipId) {
        long fallback=shipId,root=0;
        for(long member:members(shipId)){
            fallback=Math.min(fallback,member);
            if(!companions.contains(member)&&(root==0||member<root))root=member;
        }
        return root==0?fallback:root;
    }

    /** own 所在机体的全部 id（首位是 own）；own≤0 返回空。连接方向不论，雷达装在附属船上也能找回主船。 */
    public long[] members(long own) {
        if (own <= 0L) return NONE;
        if (!adj.containsKey(own)) return new long[]{own};
        Set<Long> seen = new LinkedHashSet<>();
        ArrayDeque<Long> open = new ArrayDeque<>();
        seen.add(own);
        open.add(own);
        while (!open.isEmpty() && seen.size() < MAX_MEMBERS) {
            Set<Long> next = adj.get(open.poll());
            if (next == null) continue;
            for (long n : next) {
                if (seen.size() >= MAX_MEMBERS) break;
                if (seen.add(n)) open.add(n);
            }
        }
        long[] out = new long[seen.size()];
        int i = 0;
        for (long id : seen) out[i++] = id;
        return out;
    }

    public static boolean contains(long[] ids, long id) {
        if (ids == null || id == 0L) return false;
        for (long x : ids) {
            if (x == id) return true;
        }
        return false;
    }
}
