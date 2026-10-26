package com.yourname.radaraddon.ecs2;

/**
 * Per-console rejection counts since the console loaded (runtime only, never saved).
 * The diag log and the screen read the same numbers, so "why didn't it fire" has one answer.
 */
public final class EcsRejectTally {
    private final int[] counts = new int[EcsRejectReason.values().length];
    private long total;

    public void add(EcsRejectReason r) {
        if (r == null || r == EcsRejectReason.NONE) return;
        if (counts[r.ordinal()] < Integer.MAX_VALUE) counts[r.ordinal()]++;
        total++;
    }

    public int count(EcsRejectReason r) {
        return r == null ? 0 : counts[r.ordinal()];
    }

    public long total() {
        return total;
    }

    public void clear() {
        java.util.Arrays.fill(counts, 0);
        total = 0;
    }

    /** Copy indexed by {@link EcsRejectReason#code}. */
    public int[] snapshot() {
        int max = 0;
        for (EcsRejectReason r : EcsRejectReason.values()) max = Math.max(max, r.code);
        int[] out = new int[max + 1];
        for (EcsRejectReason r : EcsRejectReason.values()) out[r.code] = counts[r.ordinal()];
        return out;
    }

    /** "原因=次数" for the top reasons, for the diag log summary line. */
    public String summary(int top) {
        StringBuilder sb = new StringBuilder();
        boolean[] used = new boolean[counts.length];
        for (int k = 0; k < top; k++) {
            int best = -1;
            for (int i = 1; i < counts.length; i++) {
                if (!used[i] && counts[i] > 0 && (best < 0 || counts[i] > counts[best])) best = i;
            }
            if (best < 0) break;
            used[best] = true;
            if (sb.length() > 0) sb.append(' ');
            sb.append(EcsRejectReason.values()[best].name()).append('=').append(counts[best]);
        }
        return sb.length() == 0 ? "-" : sb.toString();
    }
}
