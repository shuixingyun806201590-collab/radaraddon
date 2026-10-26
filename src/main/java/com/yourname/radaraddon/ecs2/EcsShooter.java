package com.yourname.radaraddon.ecs2;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.Set;

/**
 * Weapon adapter for one controlled launcher / gun (top-level: used on the server tick path).
 * Envelope, readiness and ammunition come back as an {@link EcsShooterState}; firing goes through the
 * weapon's own launch path, never a new projectile type.
 */
public interface EcsShooter {
    EcsShooterKind kind();

    BlockPos pos();

    EcsShooterState state(ServerLevel level, int index, boolean enabled);

    /**
     * Fire one round at a measured track.
     * @param excludedVls VLS cells the operator switched off
     * @return interceptor entity id (&gt;0), 0 = launched but not followable, -1 = refused
     */
    int fire(ServerLevel level, BlockPos console, EcsTrackView track, Set<BlockPos> excludedVls);

    /** Expected flight time (ticks) for ledger bounds. */
    long flightTicks(ServerLevel level, EcsTrackView track);
}
