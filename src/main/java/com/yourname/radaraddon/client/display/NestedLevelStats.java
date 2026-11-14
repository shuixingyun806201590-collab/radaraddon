package com.yourname.radaraddon.client.display;

import java.util.Locale;

/**
 * One feed's nested level renders over a reporting window. Pure counters; the caller supplies the clock.
 * <ul>
 * <li>renders / total / max: captures which ran a second {@code GameRenderer.renderLevel} and what they cost;</li>
 * <li>skipped: a capture was due but was refused before rendering (screen open, lens chunk missing, no target);</li>
 * <li>stale: a capture rendered but put no new picture in the feed, which keeps showing the old one;</li>
 * <li>max gap: longest time between two delivered pictures.</li>
 * </ul>
 */
final class NestedLevelStats {
    static final long WINDOW_NANOS = 1_000_000_000L;

    private final String feed;
    private long windowStart;
    private long lastDelivered;
    private int renders, skipped, stale;
    private long total, max, maxGap;

    NestedLevelStats(String feed) {
        this.feed = feed;
    }

    void rendered(long now, long nanos, boolean delivered) {
        open(now);
        renders++;
        total += nanos;
        max = Math.max(max, nanos);
        if (!delivered) {
            stale++;
            return;
        }
        if (lastDelivered != 0L) maxGap = Math.max(maxGap, now - lastDelivered);
        lastDelivered = now;
    }

    void skipped(long now) {
        open(now);
        skipped++;
    }

    private void open(long now) {
        if (windowStart == 0L) windowStart = now == 0L ? 1L : now;
    }

    /** One line when the window has run for a second and saw anything; otherwise null. Starts a new window. */
    String report(long now) {
        if (windowStart == 0L || now - windowStart < WINDOW_NANOS) return null;
        String line = String.format(Locale.ROOT,
                "%s feed=%s renders=%d total_ms=%.1f max_ms=%.1f skipped=%d stale=%d max_gap_ms=%.0f window_ms=%.0f",
                NestedLevelProbe.PREFIX, feed, renders, total / 1.0e6, max / 1.0e6, skipped, stale, maxGap / 1.0e6,
                (now - windowStart) / 1.0e6);
        windowStart = 0L;
        renders = skipped = stale = 0;
        total = max = maxGap = 0L;
        return line;
    }
}
