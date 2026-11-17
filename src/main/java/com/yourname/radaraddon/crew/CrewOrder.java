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

    public CrewOrder(ResourceKey<Level> dim, BlockPos seat, @Nullable UUID issuer, long now) {
        this.dim = dim;
        this.seat = seat.immutable();
        this.issuer = issuer;
        this.since = now;
    }
}
