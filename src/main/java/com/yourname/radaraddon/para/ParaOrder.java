package com.yourname.radaraddon.para;

import com.yourname.radaraddon.hullwalk.ShipRouteStep;
import com.yourname.radaraddon.hullwalk.mc.HullSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * PA-1 (card 3.2): one paratrooper's boarding (or leaving) order. Memory only - never saved (a carrier with its rider is saved
 * and handled as an orphan after a reload, card 3.2-6). Phases: PLAN (route searched at tick END, a few per tick, K6), WORLD
 * (walking to the outside station, {@link ParaBoardGoal}), CARRIER (carried through the cabin, {@link ParaBoarding#tickEnd}).
 * Top-level (tick data).
 */
public final class ParaOrder {
    public static final int PLAN = 0, WORLD = 1, CARRIER = 2;

    final UUID trooper, owner;
    final ResourceKey<Level> dim;
    final long shipId;
    final HullSnapshot snap;
    /** Leaving (walks the boarding route backwards); a jump order turned back becomes a boarding one (PA-2 BACK). */
    boolean exit;
    /** Seat block (shipyard) and its snapshot-local cell; for a leaving order the seat being left. */
    BlockPos seat;
    int[] seatL;
    /** Outside stations (snapshot-local feet cells) this order may use; the route's own one once planned. */
    List<int[]> stations;
    @Nullable List<ShipRouteStep> route;
    int phase = PLAN;
    @Nullable UUID carrier;
    int i;
    double along;
    long started, stillTicks, lastRenew, waitSince = -1;
    /**
     * PA-2: a jump order (out of the seat to the jump door's inside cell, waits there on the carrier; its seat stays reserved
     * - review 8.1 M2) and a stay order (in flight a failure keeps him on his carrier in the cabin until the plane is down,
     * review 8.1 B1). {@code hookFails}: hook-up refusals at the door (H1).
     */
    boolean jump, stay;
    int hookFails;
    /** PA-2: a jump order turned back to a seat - its route starts in the cabin, not at an outside station. */
    boolean back;
    /** Tick he got on his carrier: who goes first where two routes meet (K7). */
    long onCarrierAt;
    /** Last world point known for him on this order (K4: where he is set down if the plane is gone). */
    @Nullable net.minecraft.world.phys.Vec3 lastWorld;
    /** Place in the queue at its station (K7): 0 = next in. */
    int queue;
    /**
     * Order number, increasing in the order orders are made (a board command makes them nearest trooper first): the queue
     * is counted by it, not by {@link #started} - a stick sent by one command shares its start tick (user 11-18).
     */
    final long seq;
    private static long nextSeq;
    /** Single file (user 11-18): a walker ahead of him at the same entry is closer than ParaRules.FILE_GAP - stand. */
    boolean fileHold;
    /** The nearest walker ahead (looked at while standing), or null. */
    @Nullable UUID ahead;

    ParaOrder(UUID trooper, UUID owner, ResourceKey<Level> dim, long shipId, HullSnapshot snap, boolean exit, BlockPos seat, int[] seatL,
              List<int[]> stations, long now) {
        this.trooper = trooper;
        this.owner = owner;
        this.dim = dim;
        this.shipId = shipId;
        this.snap = snap;
        this.exit = exit;
        this.seat = seat.immutable();
        this.seatL = seatL;
        this.stations = stations;
        this.started = now;
        this.lastRenew = now;
        this.seq = ++nextSeq;
    }

    /** The station this order's route starts (boarding) or ends (leaving) at. */
    @Nullable
    int[] station() {
        if (route == null || route.isEmpty()) return null;
        ShipRouteStep s = exit ? route.get(route.size() - 1) : route.get(0);
        return new int[]{s.x, s.y, s.z};
    }

    @Override
    public String toString() {
        return (exit ? "out" : "in") + " phase " + phase + (route == null ? "" : " step " + i + "/" + (route.size() - 1)
                + (i + 1 < route.size() ? " -> " + route.get(i + 1) : "") + String.format(java.util.Locale.ROOT, " along %.2f", along)) + " q" + queue
                + (waitSince >= 0 ? " waiting" : "");
    }
}
