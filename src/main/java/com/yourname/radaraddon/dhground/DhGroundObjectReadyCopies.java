package com.yourname.radaraddon.dhground;

import java.util.Arrays;
import java.util.LinkedHashMap;

/** Index of current tickets, not another request queue. Only refreshed leases
 * are selectable. An unlit chunk cannot repeatedly outrank its neighbours. */
final class DhGroundObjectReadyCopies {
    private final DhGroundObjectEntry[] slots = new DhGroundObjectEntry[
            DhGroundObjectPrepareQueue.MAX_ACTIVE + DhGroundObjectPrepareQueue.MAX_READY];
    private long stamp = Long.MIN_VALUE;
    private int count, consecutive;

    void offer(DhGroundObjectEntry e, long tick) {
        if (stamp != tick) { clear(); stamp = tick; }
        if (e.preparedAt == tick || count == slots.length) return;
        e.preparedAt = tick;
        slots[count++] = e;
    }

    boolean waiting(long tick) {
        if (stamp != tick) clear();
        return count > 0;
    }

    DhGroundObjectEntry poll(LinkedHashMap<Long, DhGroundObjectEntry> pending, long tick) {
        if (waiting(tick) && (consecutive < 3 || pending.isEmpty())) {
            int best = 0;
            for (int i = 1; i < count; i++)
                if (slots[i].lastAttempt < slots[best].lastAttempt) best = i;
            var e = slots[best];
            slots[best] = slots[--count];
            slots[count] = null;
            pending.remove(e.key, e);
            return e;
        }
        if (pending.isEmpty()) return null;
        var it = pending.values().iterator();
        var e = it.next();
        it.remove();
        // One turn for ordinary discovery, even if its head was unloaded.
        consecutive = 0;
        return e;
    }

    void attempt(DhGroundObjectEntry e, long tick) {
        e.lastAttempt = tick;
        consecutive = e.preparedAt == tick ? Math.min(3, consecutive + 1) : 0;
    }

    void clear() {
        Arrays.fill(slots, 0, count, null);
        count = 0;
    }
}
