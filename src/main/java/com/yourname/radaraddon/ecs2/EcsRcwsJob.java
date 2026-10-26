package com.yourname.radaraddon.ecs2;

/** RCWS assignment serviced every tick until the next scan replaces it. */
public record EcsRcwsJob(EcsShooterState station, EcsTrackView track, long scanTick, long untilTick) {}
