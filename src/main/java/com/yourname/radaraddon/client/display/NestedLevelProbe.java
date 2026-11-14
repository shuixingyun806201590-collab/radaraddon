package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Evidence for the wall feeds which still run a second {@code GameRenderer.renderLevel} while a shader pack is
 * on (missile chase / seeker, periscope offline capture). Counts only; it changes nothing about the capture.
 * With a pack on, each feed logs at most one line a second, and only for seconds in which it was active.
 * Without a pack nothing is measured or logged. Search the log for {@link #PREFIX}.
 */
public final class NestedLevelProbe {
    public static final String PREFIX = "[SHD2-NESTED]";

    private static final Map<String, NestedLevelStats> FEEDS = new HashMap<>();
    static Consumer<String> out = line -> RadarAddonMod.LOGGER.info(line);

    private NestedLevelProbe() {}

    /** Start of a capture; 0 when no pack is on (then {@link #end} does nothing). */
    public static long begin() {
        return ShaderPipelineCompat.packInUse() ? Math.max(1L, System.nanoTime()) : 0L;
    }

    /** @param delivered the feed received a new picture from this capture */
    public static void end(String feed, long start, boolean delivered) {
        if (start == 0L) return;
        end(feed, start, System.nanoTime(), delivered);
    }

    static void end(String feed, long start, long now, boolean delivered) {
        NestedLevelStats stats = FEEDS.computeIfAbsent(feed, NestedLevelStats::new);
        stats.rendered(now, now - start, delivered);
        flush(stats, now);
    }

    /** A capture was due and refused before rendering. */
    public static void skipped(String feed) {
        if (ShaderPipelineCompat.packInUse()) skipped(feed, System.nanoTime());
    }

    static void skipped(String feed, long now) {
        NestedLevelStats stats = FEEDS.computeIfAbsent(feed, NestedLevelStats::new);
        stats.skipped(now);
        flush(stats, now);
    }

    private static void flush(NestedLevelStats stats, long now) {
        String line = stats.report(now);
        if (line != null) out.accept(line);
    }
}
