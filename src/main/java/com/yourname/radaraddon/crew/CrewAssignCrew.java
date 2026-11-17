package com.yourname.radaraddon.crew;

import java.util.UUID;

/** CREW-P1: a crew member for {@link CrewSeatAssign}: id and world position. Top-level. */
public record CrewAssignCrew(UUID id, double[] pos) {}
