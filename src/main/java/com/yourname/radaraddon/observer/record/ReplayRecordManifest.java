package com.yourname.radaraddon.observer.record;

import java.util.ArrayList;
import java.util.List;

/**
 * recording.properties of one server recording (OBS-07). finished=false while it records (or after a crash, until the store recovers
 * it). Top-level record; IO-thread owned once handed over.
 */
public record ReplayRecordManifest(String id, String name, String startedBy, long startedAtEpochMs, boolean finished, String stopReason,
                                   long durationMs, List<ReplayRecordSegmentInfo> segments) {
    public ReplayRecordManifest {
        segments = List.copyOf(segments);
    }

    public long bytes() {
        long n = 0;
        for (ReplayRecordSegmentInfo s : segments) n += s.bytes();
        return n;
    }

    ReplayRecordManifest with(ReplayRecordSegmentInfo segment) {
        List<ReplayRecordSegmentInfo> next = new ArrayList<>(segments);
        next.add(segment);
        return new ReplayRecordManifest(id, name, startedBy, startedAtEpochMs, finished, stopReason, Math.max(durationMs, segment.startMs() + segment.durationMs()), next);
    }

    ReplayRecordManifest finish(String reason, long duration) {
        return new ReplayRecordManifest(id, name, startedBy, startedAtEpochMs, true, reason, Math.max(durationMs, duration), segments);
    }
}
