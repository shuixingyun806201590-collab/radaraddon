package com.yourname.radaraddon.ecs2;

import java.util.UUID;

/** A semi-automatic recommendation waiting for the operator. */
public record EcsPending(UUID threat, EcsShooterKind kind, int shooterIndex, EcsThreatClass cls,
                         long createdTick, boolean confirmed) {
    public EcsPending confirm() {
        return new EcsPending(threat, kind, shooterIndex, cls, createdTick, true);
    }
}
