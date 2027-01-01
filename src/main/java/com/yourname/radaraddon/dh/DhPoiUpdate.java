package com.yourname.radaraddon.dh;

/** Tick-owned publication metadata, never a retained chunk. */
final class DhPoiUpdate {
    final long key;
    long revision = 1, editedAt, nextTry, submittedRevision = -1, submittedAt;
    long attemptedRevision, abandonedRevision = -1;
    int attempts;
    boolean loadedRoad;
    DhPoiPublishHandle handle;
    DhPoiUpdate(long key, long tick) { this.key = key; editedAt = tick; nextTry = tick + DhPoiUpdates.QUIET_TICKS; }
    void changed(long tick) {
        revision++; editedAt = tick; nextTry = tick + DhPoiUpdates.QUIET_TICKS;
        // A later real edit must not shorten the previous accepted submission's
        // finite grace: DH can coalesce overlapping native chunk updates internally.
        if (submittedRevision >= 0) nextTry = Math.max(nextTry, submittedAt + DhPoiUpdates.GRACE_TICKS);
        attempts = 0; abandonedRevision = -1;
    }
    boolean releasable(long tick) {
        return abandonedRevision == revision
                || (submittedRevision == revision && tick - submittedAt >= DhPoiUpdates.GRACE_TICKS);
    }
}
