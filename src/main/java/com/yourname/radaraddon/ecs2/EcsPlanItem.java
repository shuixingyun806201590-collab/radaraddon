package com.yourname.radaraddon.ecs2;

import java.util.UUID;

/**
 * One planned shot. {@code shooterIndex} is -1 for the VLS pool (the fire control picks the cell).
 * {@code rounds} > 1 only for ripple / salvo. {@code origin} says why it fires (auto, confirmed, timeout,
 * manual) or {@link EcsLogCode#RECOMMEND} for a card still waiting.
 */
public record EcsPlanItem(UUID threat, EcsShooterKind kind, int shooterIndex, int rounds, EcsThreatClass cls,
                          EcsLogCode origin) {}
