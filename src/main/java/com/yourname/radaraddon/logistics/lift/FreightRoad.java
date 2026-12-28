package com.yourname.radaraddon.logistics.lift;

import java.util.function.LongPredicate;

/** Always check the next road sample. Sweep the remaining route incrementally; never rescan a whole map per truck. */
public final class FreightRoad {
    public static final int BUDGET = 4;
    public int cursor = -1, blocked = -1;
    private long retry;

    public void reset() {
        cursor = blocked = -1;
        retry = 0;
    }

    public boolean open(long[] route, int index, boolean returning, long now, LongPredicate passable) {
        if (index < 0 || index >= route.length) return false;
        int dir = returning ? -1 : 1;
        int remaining = BUDGET;
        if (blocked >= 0 && blocked < route.length && (blocked - index) * dir >= 0) {
            if (now < retry) return false;
            if (!passable.test(route[blocked])) return close(blocked, now);
            remaining--;
        }
        blocked = -1;
        if (!passable.test(route[index])) return close(index, now);
        int next = index + dir;
        if (next < 0 || next >= route.length) return true;
        if (cursor < 0 || cursor >= route.length || (cursor - index) * dir <= 0) cursor = next;
        while (--remaining > 0) {
            if (!passable.test(route[cursor])) return close(cursor, now);
            cursor += dir;
            if (cursor < 0 || cursor >= route.length) {
                cursor = next;
                break;
            }
        }
        return true;
    }

    private boolean close(int at, long now) {
        blocked = at;
        retry = now + 20;
        return false;
    }
}
