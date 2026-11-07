package com.yourname.radaraddon.observer.record;

import java.util.List;
import java.util.UUID;

/**
 * Immutable table snapshot of a closed segment (OBS-07), handed from the server thread to the IO thread: the client file header
 * (dimension, start time, stop reason, kind palette, munition rows and their kind index, bodies) and the frame count of the frame bytes
 * the IO thread already appended. Top-level record.
 */
public record ReplayRecordHeader(String dimension, String mapKey, int index, long startedAtEpochMs, String stopReason, List<String> kinds,
                                 List<UUID> munitions, List<Integer> munitionKinds, List<ReplayRecordBody> bodies, int frames,
                                 long durationMs,List<com.yourname.radaraddon.observer.ReplayCombatEvent> events) {
}
