package com.yourname.radaraddon.ecs2;

import java.util.UUID;

/**
 * ECS-2 annotation of one measured track (joined to the main ECS track list by UUID on the client).
 * @param intentMask   weapon families planned / recommended / engaged ({@link EcsShooterKind#bit()})
 * @param liveMask     families with a round in flight
 * @param opportunities remaining intercept chances before the inner zone, -1 = not closing
 */
public record EcsFrameTrack(UUID id, int cls, int value, int reason, int intentMask, int liveMask,
                            int opportunities, int fired) {}
