package com.yourname.radaraddon.dh;

import java.util.Iterator;
import java.util.LinkedHashMap;

/** Bounded, coalesced edit revisions. API return is deliberately NOT a saved/visible acknowledgement. */
final class DhPoiUpdates {
    static final int CAPACITY = 256, QUIET_TICKS = 10, GRACE_TICKS = 40, MAX_ATTEMPTS = 3;
    private final LinkedHashMap<Long, DhPoiUpdate> edits = new LinkedHashMap<>();
    long submittedUnconfirmed, failed, dropped;
    java.util.function.LongConsumer acceptedRoad;

    /** A late watch may see a road before a native viewer lease exists. Use the
     * same revision/quiet period, reserving room for live construction edits. */
    boolean road(int x, int z, long tick, boolean edited) {
        long key = key(x, z);
        DhPoiUpdate old = edits.get(key);
        if (old == null) {
            if (edits.size() >= CAPACITY * 3 / 4) return false;
            edits.put(key, old = new DhPoiUpdate(key, tick));
        } else if (edited && old.editedAt!=tick) old.changed(tick);
        old.loadedRoad = true;
        return true;
    }

    boolean hasRoads() {
        for (DhPoiUpdate edit : edits.values()) if (edit.loadedRoad) return true;
        return false;
    }

    void roadUnloaded(int x, int z) {
        long key=key(x,z);
        DhPoiUpdate edit=edits.get(key);
        if(edit!=null && edit.loadedRoad)edits.remove(key);
    }

    void changed(int x, int z, long tick) {
        long key = key(x, z);
        DhPoiUpdate old = edits.get(key);
        if (old != null) { old.changed(tick); return; }
        if (edits.size() >= CAPACITY) { dropped++; return; }
        edits.put(key, new DhPoiUpdate(key, tick));
    }
    boolean published(int x, int z) {
        DhPoiUpdate edit = edits.get(key(x, z));
        return edit != null && edit.submittedRevision == edit.revision;
    }
    boolean submittedRoad(int x,int z) {
        DhPoiUpdate edit=edits.get(key(x,z));
        return edit!=null && edit.loadedRoad && edit.submittedRevision==edit.revision;
    }
    boolean releasable(int x, int z, long tick) {
        DhPoiUpdate edit = edits.get(key(x, z));
        return edit == null || edit.releasable(tick);
    }
    /** This only reads our own handle states; the adapter performs all foreign calls off-thread. */
    void poll(DhPoiDhAccess access, long tick) {
        for (Iterator<DhPoiUpdate> it = edits.values().iterator(); it.hasNext();) {
            DhPoiUpdate edit = it.next();
            if (edit.handle != null) {
                DhPoiPublishState state = access.poll(edit.handle);
                if (!edit.handle.terminal()) continue;
                edit.handle = null;
                if (state == DhPoiPublishState.SUBMITTED_UNCONFIRMED) {
                    edit.submittedRevision = edit.attemptedRevision;
                    edit.submittedAt = tick; submittedUnconfirmed++;
                    if (edit.loadedRoad && edit.submittedRevision == edit.revision && acceptedRoad != null)
                        acceptedRoad.accept(edit.key);
                    // DH may have coalesced an overlapping chunk update internally. A later edit
                    // waits a finite grace before resubmission; neither return proves capture.
                    edit.nextTry = Math.max(edit.nextTry, tick + GRACE_TICKS);
                } else {
                    failed++;
                    if (edit.attemptedRevision == edit.revision) {
                        if (++edit.attempts >= MAX_ATTEMPTS) edit.abandonedRevision = edit.revision;
                        edit.nextTry = tick + 40L * edit.attempts;
                    }
                }
            }
            if (edit.releasable(tick) || tick - edit.editedAt > 1200) it.remove();
        }
    }
    /** Round-robin by reinserting on submission: continuous edits cannot starve other chunks. */
    DhPoiUpdate next(long tick) {
        for (DhPoiUpdate edit : edits.values())
            if (edit.handle == null && edit.submittedRevision != edit.revision
                    && edit.abandonedRevision != edit.revision && tick >= edit.nextTry) return edit;
        return null;
    }
    void submitted(DhPoiUpdate edit, DhPoiPublishHandle handle) {
        edit.handle = handle; edit.attemptedRevision = edit.revision;
        edits.remove(edit.key); edits.put(edit.key, edit);
    }
    void later(DhPoiUpdate edit, long tick) {
        edit.nextTry = tick + QUIET_TICKS;
        edits.remove(edit.key); edits.put(edit.key, edit);
    }
    int size() { return edits.size(); }
    void clear() { edits.clear(); }
    static long key(int x, int z) { return (x & 0xffffffffL) | ((long) z << 32); }
    static int x(long key) { return (int) key; }
    static int z(long key) { return (int) (key >> 32); }
}
