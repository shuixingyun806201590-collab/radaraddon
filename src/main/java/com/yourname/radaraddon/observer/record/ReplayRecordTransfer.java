package com.yourname.radaraddon.observer.record;

import java.util.UUID;

/** A segment download in progress (OBS-07): whole file in memory (≤ 96 MiB, at most MAX_TRANSFERS at once), next piece. Top-level class. */
final class ReplayRecordTransfer {
    final UUID player;
    final int ticket;
    final String recordingId, file;
    final byte[] data;
    int next;

    ReplayRecordTransfer(UUID player, int ticket, String recordingId, String file, byte[] data) {
        this.player = player;
        this.ticket = ticket;
        this.recordingId = recordingId;
        this.file = file;
        this.data = data;
    }
}
