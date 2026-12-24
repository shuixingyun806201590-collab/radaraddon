package com.yourname.radaraddon.debug;

import java.util.Arrays;
import java.util.Locale;

/** Constructed on export only. Classify by observed activity, never infer a launch from a distance. */
public final class AirCombatReport {
    private static final String[] LABELS = { "other", "CBC only", "IR >96m", "IR <=96m", "IR + CBC", "IR first seen (overlap)" };
    private final long[][] times;
    private final int[] count = new int[LABELS.length];
    private final int[] spikes = new int[LABELS.length];
    private final long[] sums = new long[LABELS.length];
    private final long[] maximumUs = new long[6];
    private final long[] details=new long[16];
    private long smoke, admitted, plume, emitted, pilot, yields, queue, views;
    private long cbcUntil = Long.MIN_VALUE, firstUntil = Long.MIN_VALUE;

    public AirCombatReport(int frames) {
        times = new long[LABELS.length][frames];
    }

    public void frame(long start, long duration, long flags, long[] row, int at) {
        if (flags != 0 || duration <= 0) {
            cbcUntil = firstUntil = Long.MIN_VALUE;
            return;
        }
        // Tick and draw can fall into different render intervals. Bridge up to two client ticks.
        if ((int)row[at+1] != 0 || (int)row[at+2] != 0) cbcUntil = start + duration + 100_000_000L;
        if ((int)row[at+12] != 0) firstUntil = start + duration + 250_000_000L;
        boolean cbc = start < cbcUntil;
        boolean ir = (int)row[at+3] != 0;
        boolean near = (row[at+3] >>> 32) <= 9_600;
        int group = ir ? (cbc ? 4 : near ? 3 : 2) : (cbc ? 1 : 0);
        add(group,duration);
        for(int k=0;k<8;k++) {
            long word=row[at+13+k];
            details[k*2]+=word & 0xffffffffL;
            details[k*2+1]+=word >>> 32;
        }
        if (start < firstUntil) add(5,duration);
        smoke += row[at] & 0xffffffffL;
        admitted += row[at] >>> 32;
        plume += row[at+9] & 0xffffffffL;
        emitted += row[at+9] >>> 32;
        pilot += row[at+10] & 0xffffffffL;
        yields += row[at+10] >>> 32;
        queue += row[at+11] & 0xffffffffL;
        views += row[at+12] & 0xffffffffL;
        peak(0, row[at+1] >>> 32);
        peak(1, row[at+2] >>> 32);
        peak(2, row[at+4] >>> 32);
        peak(3, row[at+6] & 0xffffffffL);
        peak(4, row[at+8] >>> 32);
        peak(5, row[at+11] >>> 32);
    }

    private void peak(int i, long value) { maximumUs[i] = Math.max(maximumUs[i],value); }

    private void add(int group, long duration) {
        times[group][count[group]++] = duration;
        sums[group] += duration;
        if (duration > 50_000_000L) spikes[group]++;
    }

    public void append(StringBuilder out) {
        out.append("Air observations (context_flags=0). CBC includes 100ms after last activity. ")
           .append("First seen includes 250ms after a new track, including resubscription. ")
           .append("Other may contain unrelated combat. No attribution implied.\n");
        for (int i=0;i<count.length;i++) {
            int n = count[i];
            if (n == 0) continue;
            Arrays.sort(times[i],0,n);
            out.append(String.format(Locale.ROOT,
                    "  %s n=%d fps=%.1f p99_ms=%.2f max_ms=%.2f over50=%d%n",
                    LABELS[i],n,n*1e9/sums[i],times[i][(int)Math.ceil(n*.99)-1]/1e6,times[i][n-1]/1e6,spikes[i]));
        }
        out.append("  smoke admitted/requested=").append(admitted).append('/').append(smoke)
           .append(" plume=").append(emitted).append('/').append(plume)
           .append(" IR new tracks=").append(views).append(" pilot deferrals=").append(pilot)
           .append(" RPL yields=").append(yields).append(" dequeue attempts=").append(queue).append('\n');
        out.append("  integrated reports (counts, no projectile identity): capital light/heavy=")
           .append(details[0]).append('/').append(details[1]).append(" other town light/heavy=")
           .append(details[2]).append('/').append(details[3]).append(" aircraft tail/nose=")
           .append(details[8]).append('/').append(details[9]).append('\n');
        out.append("  main-thread allocated bytes (nested, not retained): chunk packet=").append(details[4])
           .append(" CBC tick=").append(details[5]).append(" map tick=").append(details[6])
           .append(" metered frames=").append(details[7]).append('\n');
        out.append("  CBC visual stream (ticks and draws included in CBC): batches=").append(details[10])
           .append(" segments=").append(details[11]).append(" ticks=").append(details[12])
           .append(" draws=").append(details[13]).append(" rejected=").append(details[14])
           .append(" expired=").append(details[15]).append('\n');
        out.append("  peak_us [CBC tick, CBC draw, AAM model, proxy pass, trail, RPL queue] ")
           .append(Arrays.toString(maximumUs)).append('\n');
    }
}
