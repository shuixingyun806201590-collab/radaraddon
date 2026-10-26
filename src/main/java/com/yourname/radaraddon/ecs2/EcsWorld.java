package com.yourname.radaraddon.ecs2;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Everything {@link Ecs2Station} needs from the game, for one console and one scan.
 * The live implementation is {@code EcsLiveWorld}; tests use a fake. Implementations read only loaded
 * chunks / existing block entities and never search for a target the radar did not measure.
 */
public interface EcsWorld {
    long now();

    /** Controlled weapons this scan, index-aligned with {@link #fire}. Disabled keys still listed. */
    List<EcsShooterState> shooters(Set<Long> disabled);

    /** The threat still resolves (logical identity for munitions; ship present for platforms). */
    boolean threatAlive(UUID id, long shipId);

    boolean interceptorFlying(int entityId);

    EcsHitReceipt receipt(UUID id);

    /** Another console in this dimension already has a live interceptor on this threat. */
    boolean engagedElsewhere(UUID id);

    /**
     * Launch one round of a planned item at the measured track.
     * @return interceptor entity id (&gt;0), 0 when launched but not followable (fleet hatch), -1 on failure
     */
    int fire(EcsPlanItem item, EcsTrackView track, EcsShooterState shooter);

    /** Expected flight time of a round we cannot follow (ticks). */
    long expectedFlightTicks(EcsShooterState shooter, EcsTrackView track);

    void guns(EcsGunPolicy policy, List<EcsTrackView> targets);

    /** Drive one RCWS station at the track for this tick (aim, fire when on target). */
    void rcws(EcsShooterState station, EcsTrackView target, int ageTicks);

    double vlsSpeedBpt();

    double samSpeedBpt();

    /** World x,y,z,vx,vy,vz (per tick) of a flying interceptor, or null. */
    double[] interceptorState(int entityId);

    void diag(String category, String message);
}
