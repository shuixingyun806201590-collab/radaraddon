package com.yourname.radaraddon.crew;

/** CREW-P1: {@link CrewSeatCheck} result: action; target = candidate index for MOVE; misses; goneAt (-1 none). Top-level. */
public record CrewSeatVerdict(int action, int target, int misses, long goneAt) {}
