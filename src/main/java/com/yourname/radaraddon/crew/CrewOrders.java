package com.yourname.radaraddon.crew;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * CREW-P1: crew member UUID -> boarding order, for ours and TAOV crew alike. Server thread only; cleared on server stop.
 * Transient by design: after a restart nobody is half-way through boarding (CrewBoardState.loadState). Top-level.
 */
public final class CrewOrders {
    private CrewOrders() {}

    private static final Map<UUID, CrewOrder> BY_CREW = new HashMap<>();

    public static void put(UUID crew, CrewOrder o) {
        if (crew != null && o != null) BY_CREW.put(crew, o);
    }

    public static CrewOrder get(UUID crew) {
        return crew == null ? null : BY_CREW.get(crew);
    }

    public static void remove(UUID crew) {
        if (crew != null) BY_CREW.remove(crew);
    }

    public static boolean has(UUID crew) {
        return crew != null && BY_CREW.containsKey(crew);
    }

    public static int size() {
        return BY_CREW.size();
    }

    /**
     * Code review 6: drops orders nobody is carrying out - the crew member unloaded or vanished mid-walk (its goal stopped
     * ticking). A live order restarts its clock at least every walk timeout, so one older than the reservation is dead; the seat
     * reservation itself expires on its own. Returns how many went.
     */
    static int purge(long now) {
        int before = BY_CREW.size();
        BY_CREW.values().removeIf(o -> now - o.since > CrewRules.RESERVATION_TICKS);
        return before - BY_CREW.size();
    }

    static void clear() {
        BY_CREW.clear();
    }
}
