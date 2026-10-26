package com.yourname.radaraddon.ecs2;

import java.util.UUID;

/** A semi-automatic card on the wire: age and timeout in ticks (timeout 0 = waits for the operator). */
public record EcsFrameCard(UUID threat, int kind, int shooterIndex, int cls, int ageTicks, int timeoutTicks,
                           boolean confirmed) {}
