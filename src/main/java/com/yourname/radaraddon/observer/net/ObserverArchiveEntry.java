package com.yourname.radaraddon.observer.net;

import java.util.List;

/** One server recording in a listing (OBS-07): manifest summary and its first MAX_SEGMENTS segments. Top-level record. */
public record ObserverArchiveEntry(String id, String name, String startedBy, long startedAtEpochMs, long durationMs, boolean finished,
                                   long bytes, List<ObserverArchiveSegment> segments) {
    public static final int MAX_ID = 64, MAX_NAME = 64, MAX_BY = 32, MAX_SEGMENTS = 48;

    public ObserverArchiveEntry {
        segments = segments == null ? null : List.copyOf(segments);
    }

    public boolean valid() {
        if (id == null || id.isEmpty() || id.length() > MAX_ID || name == null || name.length() > MAX_NAME
                || startedBy == null || startedBy.length() > MAX_BY || startedAtEpochMs < 0 || durationMs < 0 || bytes < 0
                || segments == null || segments.size() > MAX_SEGMENTS) return false;
        for (ObserverArchiveSegment s : segments) if (s == null || !s.valid()) return false;
        return true;
    }
}
