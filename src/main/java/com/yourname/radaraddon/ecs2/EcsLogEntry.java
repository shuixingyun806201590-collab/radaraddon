package com.yourname.radaraddon.ecs2;

/** One engagement log line. {@code target} is the 4-hex short id, {@code arg} a code-specific number. */
public record EcsLogEntry(long tick, EcsLogCode code, int kind, int cls, String target, int arg) {}
