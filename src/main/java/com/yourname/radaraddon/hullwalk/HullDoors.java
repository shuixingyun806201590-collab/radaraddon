package com.yourname.radaraddon.hullwalk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongPredicate;

/**
 * Shared hull walking (CREW-P1b card 3.1, R7): the ledger of the doors and hatches a boarding / leaving party opens. A door is
 * closed again only if it was closed before we opened it, once nobody still on their way will pass it and nobody stands in it.
 * Somebody who stops early (boarded directly, died, order ended) leaves the list the same way. Keys are ship cells
 * ({@link ShipCells#key}); "who" is any id. One ledger per ship. Pure, top-level.
 */
public final class HullDoors {
    private static final class Door {
        Boolean wasClosed;            // null until somebody opens it
        final Set<String> pending = new HashSet<>();
    }

    private final Map<Long, Door> doors = new HashMap<>();

    /** {@code who}'s route goes through this door. */
    public void willPass(String who, long cell) {
        doors.computeIfAbsent(cell, k -> new Door()).pending.add(who);
    }

    /** About to open the door: the first opener records whether it was closed. */
    public void opening(long cell, boolean wasClosed) {
        Door d = doors.computeIfAbsent(cell, k -> new Door());
        if (d.wasClosed == null) d.wasClosed = wasClosed;
    }

    /** {@code who} has left the door cell for good; true = close it now. */
    public boolean passed(String who, long cell, boolean occupied) {
        Door d = doors.get(cell);
        if (d == null) return false;
        d.pending.remove(who);
        return settle(cell, d, occupied);
    }

    /** {@code who} stops early: the doors to close now (closed before, nobody left to pass, nobody in them). */
    public List<Long> exit(String who, LongPredicate occupied) {
        List<Long> close = new ArrayList<>();
        for (Map.Entry<Long, Door> e : new ArrayList<>(doors.entrySet())) {
            e.getValue().pending.remove(who);
            // also a door passed while somebody still stood in it: nobody left to pass -> settle it now
            if (e.getValue().pending.isEmpty() && settle(e.getKey(), e.getValue(), occupied != null && occupied.test(e.getKey()))) close.add(e.getKey());
        }
        return close;
    }

    /** Doors nobody will pass any more and nobody stands in: to close now (a periodic sweep; "who" = nobody). */
    public List<Long> sweep(LongPredicate occupied) {
        return exit("", occupied);
    }

    private boolean settle(long cell, Door d, boolean occupied) {
        if (!d.pending.isEmpty() || occupied) return false;
        doors.remove(cell);
        return Boolean.TRUE.equals(d.wasClosed);
    }

    public boolean tracks(long cell) {
        return doors.containsKey(cell);
    }

    public int pending(long cell) {
        Door d = doors.get(cell);
        return d == null ? 0 : d.pending.size();
    }

    public boolean isEmpty() {
        return doors.isEmpty();
    }
}
