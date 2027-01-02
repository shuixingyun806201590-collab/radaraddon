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
 * register in onAddedToWorld and are dropped here once isRemoved() (not on onRemovedFromWorld, which
 * Forge also calls when the chunk merely stops being tracked). Server thread only; cleared on server stop.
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

    private static long nanos, calls;

    /** {@code end}: false at the server tick START (fast ship-gone check), true at END (full). */
    public static void tick(boolean end) {
        if (LIVE.isEmpty()) return;
        // code re-review 2: game time only moves inside the level tick, so a cache filled at END would still answer at the next
        // START; a deletion made between the two (command, task) must be seen at START when the hook is missing
        CrewSeats.clearShipCache();
        long t0 = end ? System.nanoTime() : 0;
        List<CrewSeatEntity> copy = new ArrayList<>(LIVE);
        for (CrewSeatEntity e : copy) {
            if (e.isRemoved()) {
                LIVE.remove(e);
                continue;
            }
            if (e.level() instanceof ServerLevel sl) CrewSeats.tickSeatEntity(sl, e, end);
        }
        if (end) {   // cost evidence counts the full END pass only (START does nothing while the deleteShip hook is in)
            nanos += System.nanoTime() - t0;
            calls++;
        }
    }

    /** The live seat entity in {@code level} bound to the seat block at {@code pos}, or null. */
    @org.jetbrains.annotations.Nullable
    static CrewSeatEntity at(ServerLevel level, net.minecraft.core.BlockPos pos) {
        for (CrewSeatEntity e : LIVE) if (!e.isRemoved() && e.level() == level && pos.equals(e.seatPos)) return e;
        return null;
    }

    /** A live seat entity in {@code level} bound to seat {@code id} that still has riders, or null. */
    @org.jetbrains.annotations.Nullable
    static CrewSeatEntity riddenTwin(ServerLevel level, java.util.UUID id) {
        for (CrewSeatEntity e : LIVE) {
            if (!e.isRemoved() && e.level() == level && id.equals(e.seatId) && !e.getPassengers().isEmpty()) return e;
        }
        return null;
    }

    public static List<CrewSeatEntity> snapshot() {
        return LIVE.isEmpty() ? List.of() : new ArrayList<>(LIVE);
    }

    /** Average microseconds per END pass since start (cost evidence, r4 review 9 / code review 4). */
    public static double averageMicros() {
        return calls == 0 ? 0 : nanos / 1000.0 / calls;
    }

    public static int size() {
        return LIVE.size();
    }

    static void clear() {
        LIVE.clear();
    }
}
