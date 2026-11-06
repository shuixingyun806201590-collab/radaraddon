package com.yourname.radaraddon.observer.record;

import java.util.List;

/**
 * IO thread -> server thread (OBS-07), polled each tick: a segment was saved (bytes = the recording's total on disk), a recording
 * finished, recordings were deleted by retention, an IO failure, a listing or a segment read for a download (payload). Top-level record.
 */
public record ReplayRecordEvent(Kind kind, String recordingId, long bytes, String message, List<ReplayRecordManifest> listing,
                                byte[] data, long ticket) {
    public enum Kind { SEGMENT_SAVED, FINISHED, PRUNED, FAILED, LISTING, SEGMENT_DATA }

    static ReplayRecordEvent of(Kind kind, String id, long bytes, String message) {
        return new ReplayRecordEvent(kind, id, bytes, message, List.of(), null, 0);
    }
}
