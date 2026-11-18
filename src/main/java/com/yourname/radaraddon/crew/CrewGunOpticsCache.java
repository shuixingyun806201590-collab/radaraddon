package com.yourname.radaraddon.crew;

import java.util.HashMap;
import java.util.Map;

/**
 * CREW-P3S (card 3.1 back end, review L2'): a gun back end's optics per ship, read again after {@link #TICKS} ticks (a scope
 * taken off / flipped shows within that; no attachment callback). The last read is kept until {@link #forget} (ship deleted /
 * pooled) or {@link #clear} (server stopping) - TK-018 #1. Server thread. Pure (no Minecraft). Top-level.
 */
public final class CrewGunOpticsCache {
    /** Ticks a read is used for. */
    public static final long TICKS = 20;

    private final Map<Long, CrewGunOptics> optics = new HashMap<>();
    private final Map<Long, Long> at = new HashMap<>();

    /** The ship's optics read within the last {@link #TICKS} ticks, else null (read again). */
    public CrewGunOptics fresh(long shipId, long now) {
        Long t = at.get(shipId);
        return t != null && now - t < TICKS && now >= t ? optics.get(shipId) : null;
    }

    /** The ship's last read whatever its age (e.g. the ballistics of the last round seen in the breech); null if none. */
    public CrewGunOptics last(long shipId) {
        return optics.get(shipId);
    }

    public void put(long shipId, CrewGunOptics o, long now) {
        if (o == null) {
            forget(shipId);
            return;
        }
        optics.put(shipId, o);
        at.put(shipId, now);
    }

    /**
     * CREW-P3S user 11-18 (card 3.4): the crew changed the scope's zero - the next {@link #fresh} reads it again (the same tick),
     * the last read (its breech ballistics) kept. True when a fresh read was there.
     */
    public boolean stale(long shipId) {
        return at.remove(shipId) != null;
    }

    /** Ship deleted / pooled / its gun gone: true when something was dropped. */
    public boolean forget(long shipId) {
        at.remove(shipId);
        return optics.remove(shipId) != null;
    }

    /** Server stopping: how many ships were dropped. */
    public int clear() {
        int n = optics.size();
        optics.clear();
        at.clear();
        return n;
    }

    public int size() {
        return optics.size();
    }
}
