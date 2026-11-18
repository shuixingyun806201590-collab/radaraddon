package com.yourname.radaraddon.para;

import java.util.UUID;

/** PA-3 (card 3.1): one paratrooper of a gather - its phase and its walk to the slot. Memory only. Top-level (tick data). */
final class ParaRallyMember {
    final UUID id;
    final UUID owner;
    int phase = ParaRallyRules.AIR;
    long since;
    /** His canopy was cut / let go (PA-2): no roll, he waits to be on the ground. */
    boolean cut;
    long landedAt = Long.MIN_VALUE;
    double landX, landY, landZ;
    boolean landFlat;
    boolean slotSet;
    double slotX, slotY, slotZ;
    double best = Double.MAX_VALUE;
    /** Ticked ticks since he last came 1 block closer (H3-2: only entity-ticking ticks count); in the air waiting to land. */
    long sinceProgress, airTicked;
    long nextMove = Long.MIN_VALUE;

    ParaRallyMember(UUID id, UUID owner) {
        this.id = id;
        this.owner = owner;
    }
}
