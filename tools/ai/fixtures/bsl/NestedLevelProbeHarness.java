package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.client.ShaderPipelineCompat;
import java.util.ArrayList;
import java.util.List;

/** Nested level render evidence: silent without a pack, one line per feed per active second with one. */
public final class NestedLevelProbeHarness {
    private static final long MS = 1_000_000L;

    private static void verify(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        List<String> lines = new ArrayList<>();
        NestedLevelProbe.out = lines::add;

        ShaderPipelineCompat.active = false;
        verify(NestedLevelProbe.begin() == 0L, "no pack: nothing is timed");
        NestedLevelProbe.end("missile_chase", NestedLevelProbe.begin(), true);
        NestedLevelProbe.skipped("missile_chase");
        verify(lines.isEmpty(), "no pack: nothing is logged");

        ShaderPipelineCompat.active = true;
        verify(NestedLevelProbe.begin() != 0L, "pack: captures are timed");
        long t0 = 5_000 * MS;
        // Three captures in the first second: 12 ms, 30 ms (nothing delivered), 8 ms; one refusal.
        NestedLevelProbe.end("missile_chase", t0 - 12 * MS, t0, true);
        NestedLevelProbe.end("missile_chase", t0 + 300 * MS - 30 * MS, t0 + 300 * MS, false);
        NestedLevelProbe.skipped("missile_chase", t0 + 400 * MS);
        NestedLevelProbe.end("missile_chase", t0 + 700 * MS - 8 * MS, t0 + 700 * MS, true);
        // Another feed has its own window.
        NestedLevelProbe.end("periscope_direct", t0 + 500 * MS - 20 * MS, t0 + 500 * MS, true);
        verify(lines.isEmpty(), "at most one line a second: nothing before the window closes");
        NestedLevelProbe.end("missile_chase", t0 + 1_100 * MS - 10 * MS, t0 + 1_100 * MS, true);
        verify(lines.size() == 1, "one line when the window closes: " + lines);
        String line = lines.get(0);
        verify(line.equals("[SHD2-NESTED] feed=missile_chase renders=4 total_ms=60.0 max_ms=30.0 skipped=1 stale=1 "
                + "max_gap_ms=700 window_ms=1100"), line);
        // The next window starts empty and stays silent while the feed is idle.
        NestedLevelProbe.end("missile_chase", t0 + 1_500 * MS - 5 * MS, t0 + 1_500 * MS, true);
        verify(lines.size() == 1, "new window is still open");
        NestedLevelProbe.end("missile_chase", t0 + 9_000 * MS - 5 * MS, t0 + 9_000 * MS, true);
        verify(lines.size() == 2 && lines.get(1).contains("renders=2 total_ms=10.0 max_ms=5.0 skipped=0 stale=0 max_gap_ms=7500"),
                "second window: " + lines);
        NestedLevelProbe.skipped("periscope_direct", t0 + 2_000 * MS);
        verify(lines.size() == 3 && lines.get(2).startsWith("[SHD2-NESTED] feed=periscope_direct renders=1 total_ms=20.0")
                && lines.get(2).contains("skipped=1"), "other feed: " + lines);
        // A burst cannot flood the log: 5000 captures inside one second give one line.
        lines.clear();
        long t1 = 100_000 * MS;
        for (int i = 0; i <= 5000; i++) NestedLevelProbe.end("burst", t1 + i * MS / 5 - MS / 10, t1 + i * MS / 5, true);
        verify(lines.size() == 1 && lines.get(0).contains("feed=burst renders=5001"), "burst: " + lines.size());
        System.out.println("PASS nested render probe: silent without a pack; per-feed windows, counts, cost, gap and throttle with one");
    }
}
