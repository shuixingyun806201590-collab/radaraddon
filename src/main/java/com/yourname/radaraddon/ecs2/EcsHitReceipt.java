package com.yourname.radaraddon.ecs2;

/** One hit receipt. Top-level: read on the server tick path. */
public record EcsHitReceipt(EcsShooterKind kind, int interceptorId, long tick) {}
