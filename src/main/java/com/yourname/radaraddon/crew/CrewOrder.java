package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * CREW-P1: one boarding order (card 3.2-3/4) for a crew member - ours or a TAOV crew NPC. Lives only in memory
 * ({@link CrewOrders}); never written into the entity's NBT (TK-018 #4d for TAOV crew; ours save only FOLLOW / IDLE).
 * {@code issuer}: the player who gave it (told when it fails). {@code approach}: the standable world point beside the vehicle,
 * re-resolved while walking. Mutable fields are the state machine's. Top-level.
 */
public final class CrewOrder {
    public final ResourceKey<Level> dim;
    public final BlockPos seat;
    @Nullable public final UUID issuer;
    public int state = CrewBoardState.WALK;
    public long since;
    @Nullable public Vec3 approach;
    public boolean approachFound = true;
    public long nextApproach;
    public long nextPath;
    /** CREW-P1b: a leaving order (R2: no seat reservation); no hull route for this seat -> the P1 way; when to plan next. */
    public boolean exit, noRoute;
    public long nextRoute;
    /** CREW-P1b (R10 / R6): last tick of progress on the way to the station / approach, best distance so far, re-plans,
     *  last reservation renewal. */
    public long lastProgress, lastRenew;
    public double best = Double.POSITIVE_INFINITY;
    public int replans;
    /** CREW-P1b: was up on the vehicle when its route ended (a failed re-plan clears the run, not this). */
    public boolean onHull;
    /** CREW-P1b 3.6: place k of n in the line in front of the vehicle; reached it (the hold counts from then). */
    public int formK, formN;
    public boolean formArrived;
    /** CREW-P1c: stand still until this tick (reaction / mounting order); ticks after "По местам!" this man starts to mount. */
    public long holdUntil, mountDelay;

    public CrewOrder(ResourceKey<Level> dim, BlockPos seat, @Nullable UUID issuer, long now) {
        this.dim = dim;
        this.seat = seat.immutable();
        this.issuer = issuer;
        this.since = now;
        this.lastProgress = now;
        this.lastRenew = now;
    }
}
