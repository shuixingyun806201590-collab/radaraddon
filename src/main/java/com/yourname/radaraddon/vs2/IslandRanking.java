package com.yourname.radaraddon.vs2;

import java.util.*;
import java.util.function.ToDoubleFunction;

/** Same three measurements on each side of the bounded profile packet. */
public final class IslandRanking {
    private IslandRanking() {}

    public static float value(IslandProfileRow row, int mode) {
        return switch (mode) {
            case 1 -> row.samples()>0 ? row.meanMs() : -1;
            case 2 -> row.calls()>0 ? row.javaMs() : -1;
            default -> row.samples()>0 ? row.peakMs() : -1;
        };
    }

    public static List<IslandProfileRow> sorted(List<IslandProfileRow> rows, int mode) {
        var copy = new ArrayList<>(rows);
        copy.sort(Comparator.<IslandProfileRow>comparingDouble(r -> value(r,mode)).reversed()
                .thenComparingLong(IslandProfileRow::id));
        return copy;
    }

    // A selected ship must never push the leaders out of the packet. Interleave
    // all three lists before truncation. Do not build location/geometry for discarded rows.
    static List<Long> shortlist(Map<Long,IslandHistoryPoint> latest, long focus, int limit) {
        var peak = order(latest, p -> p.samples()>0 ? p.peakIslandNs()/1e6f : -1);
        if (peak.size()<=limit) return peak;
        var mean = order(latest,p -> p.samples()>0 ? p.totalIslandNs()/1e6f/p.samples() : -1);
        var force = order(latest,p -> p.callbacks()>0 ? p.javaNs()/1e6f : -1);
        var keep = new HashSet<Long>();
        if (latest.containsKey(focus)) keep.add(focus);
        for (int i=0; keep.size()<limit; i++) {
            for (var list:List.of(peak,mean,force)) {
                if (keep.size()==limit) break;
                long id=list.get(i);
                var p=latest.get(id);
                if (list==peak || (list==mean ? p.samples()>0 : p.callbacks()>0)) keep.add(id);
            }
        }
        peak.removeIf(id -> !keep.contains(id));
        return peak;
    }

    private static List<Long> order(Map<Long,IslandHistoryPoint> latest, ToDoubleFunction<IslandHistoryPoint> f) {
        var ids=new ArrayList<>(latest.keySet());
        ids.sort(Comparator.<Long>comparingDouble(id -> f.applyAsDouble(latest.get(id))).reversed()
                .thenComparingLong(Long::longValue));
        return ids;
    }
}
