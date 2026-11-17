package com.yourname.radaraddon.crew;

import java.util.UUID;

/** CREW-P1: {@link CrewSeatAssign} result: seat index in the input list -> crew id. Top-level. */
public record CrewAssignPick(int seat, UUID crew) {}
