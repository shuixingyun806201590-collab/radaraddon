package com.yourname.radaraddon.ecs2;

/**
 * One launched round (or one gun engagement). {@code interceptorId} is the entity id when the round is
 * a known entity, 0 otherwise; {@code expectTick} bounds a round we cannot see (fleet hatch, unloaded).
 */
public record EcsShot(EcsShooterKind kind, int interceptorId, long launchTick, long expectTick,
                      EcsShotState state, long stateTick) {
    public EcsShot with(EcsShotState next, long now) {
        return new EcsShot(kind, interceptorId, launchTick, expectTick, next, now);
    }
}
