package com.yourname.radaraddon.crew;

import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * CREW-P1 card 3.3: every crew seat entity that is in a server world, ticked from the server tick ({@link CrewEvents}) instead of
 * by the entity itself. A seat entity left in the shipyard of a deleted ship is still in the world but its chunk no longer ticks
 * entities; only this outside tick lets its check notice and bring the riders back (container real-VS spike 11-17). Entities
 * register in onAddedToWorld and leave in onRemovedFromWorld (chunk unload included). Server thread only; cleared on server stop.
 * Top-level.
 */
public final class CrewSeatTicker {
    private CrewSeatTicker() {}

    private static final Set<CrewSeatEntity> LIVE = new LinkedHashSet<>();

    static void add(CrewSeatEntity e) {
        LIVE.add(e);
    }

    static void remove(CrewSeatEntity e) {
        LIVE.remove(e);
    }

    public static void tick() {
        if (LIVE.isEmpty()) return;
        List<CrewSeatEntity> copy = new ArrayList<>(LIVE);
        for (CrewSeatEntity e : copy) {
            if (e.isRemoved()) {
                LIVE.remove(e);
                continue;
            }
            if (e.level() instanceof ServerLevel sl) CrewSeats.tickSeatEntity(sl, e);
        }
    }

    public static int size() {
        return LIVE.size();
    }

    static void clear() {
        LIVE.clear();
    }
}
