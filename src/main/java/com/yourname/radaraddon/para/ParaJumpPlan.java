package com.yourname.radaraddon.para;

import com.yourname.radaraddon.hullwalk.ShipEntry;
import com.yourname.radaraddon.hullwalk.mc.HullSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * PA-2 (card 3.1 / 3.2): one plane's drop - its stick in jump order (nearest the door first) with their seats, the jump door
 * and cable, the zone it is flying at, and the state: IDLE (ready: door, cable and stick worked out, nobody up yet), RED,
 * GREEN, HOLD, BACK, DONE. Memory only. Top-level (tick data).
 */
public final class ParaJumpPlan {
    public static final int IDLE = 0, RED = 1, GREEN = 2, HOLD = 3, BACK = 4, DONE = 5;
    static final String[] NAMES = {"IDLE", "RED", "GREEN", "HOLD", "BACK", "DONE"};

    final long shipId;
    final ResourceKey<Level> dim;
    final HullSnapshot snap;
    final ShipEntry door;
    /** The door's outside cell (snapshot-local feet): where a jumper is put, hooked up. */
    final int[] doorStation;
    /** The cable block (shipyard). */
    final BlockPos cable;
    /** Who is told (the stick's owners). */
    final Set<UUID> owners = new LinkedHashSet<>();
    /** Stick in jump order and each one's seat (shipyard). */
    final Map<UUID, BlockPos> stick = new LinkedHashMap<>();
    /** Up (a jump order given), out of the door, gone back to a seat / cabin, dead or lost. */
    final Set<UUID> up = new HashSet<>(), jumped = new HashSet<>(), back = new HashSet<>(), lost = new HashSet<>();
    final int n;
    /** The walk of the last one up (s): the red lead's route term. */
    final double lastRouteSec;
    final long preppedAt;
    ParaZone zone;
    int state = IDLE;
    long stateAt, nextStandAt, lastJumpAt = Long.MIN_VALUE / 2;
    /** Ticked ticks (the plane's chunk entity-ticking) without a jump since the state was entered: RED_TIMEOUT. */
    long waitTicks;
    /** The last reason told for not going green / holding (said once each). */
    String said = "";
    /** The last head count logged (conservation, 3.2-7). */
    String counted = "";
    /** PA-3: the gather (ParaRally stick) of those out of this plan's door; -1 until the first is out. */
    long rallyId = -1;

    ParaJumpPlan(long shipId, ResourceKey<Level> dim, HullSnapshot snap, ShipEntry door, BlockPos cable, ParaZone zone,
                 List<UUID> order, Map<UUID, BlockPos> seats, Map<UUID, UUID> ownerOf, double lastRouteSec, long now) {
        this.shipId = shipId;
        this.dim = dim;
        this.snap = snap;
        this.door = door;
        this.doorStation = door.station();
        this.cable = cable.immutable();
        this.zone = zone;
        for (UUID u : order) {
            stick.put(u, seats.get(u));
            UUID o = ownerOf.get(u);
            if (o != null) owners.add(o);
        }
        this.n = order.size();
        this.lastRouteSec = lastRouteSec;
        this.preppedAt = now;
        this.stateAt = now;
        this.nextStandAt = now;
    }

    /** Still to do something: not out, not back, not lost. */
    boolean open(UUID u) {
        return !jumped.contains(u) && !back.contains(u) && !lost.contains(u);
    }

    @Override
    public String toString() {
        return NAMES[state] + " ship " + shipId + " stick " + n + " up " + up.size() + " jumped " + jumped.size() + " back " + back.size()
                + " lost " + lost.size() + " wait " + waitTicks;
    }
}
