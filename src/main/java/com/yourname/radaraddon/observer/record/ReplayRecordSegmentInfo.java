package com.yourname.radaraddon.observer.record;

/**
 * One saved segment of a server recording (OBS-07): dimension, index within that dimension, file name in the recording's directory,
 * compressed bytes, start offset from the recording start and duration (milliseconds), frame count. Top-level record.
 */
public record ReplayRecordSegmentInfo(String dimension, int index, String file, long bytes, long startMs, long durationMs, int frames) {
}
