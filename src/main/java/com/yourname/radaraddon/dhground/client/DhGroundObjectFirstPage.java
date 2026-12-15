package com.yourname.radaraddon.dhground.client;

/**
 * One worker and one upload at a time per layer. While publishing the first
 * geometry, added neighbours don't alter any of its observed columns. Only
 * that snapshot may finish. The newer version remains dirty for the next job.
 * Replacements, removals, step changes and world changes revoke this immediately.
 * Client thread only. No chunk, job, GPU buffer or world retained.
 */
final class DhGroundObjectFirstPage {
    private long group, version, partial;
    private boolean valid;

    void begin(long key, long revision, boolean first) {
        group = key;
        version = revision;
        valid = first;
    }

    void invalidate(long key) {
        if (key == group) valid = false;
    }

    boolean current(long key, long revision, Long latest) {
        return latest != null && (revision == latest.longValue()
                || (valid && group == key && version == revision && revision < latest.longValue()));
    }

    boolean complete(long key, long revision, Long latest) {
        invalidate(key);
        if (latest != null && latest.longValue() == revision) return true;
        partial++;
        return false;
    }

    long partial() { return partial; }
    void clear() { valid = false; partial = 0; }
}
