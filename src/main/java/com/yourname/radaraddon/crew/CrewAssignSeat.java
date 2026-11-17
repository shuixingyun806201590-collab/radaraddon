package com.yourname.radaraddon.crew;

import java.util.UUID;

/** CREW-P1: a seat as {@link CrewSeatAssign} sees it. pos = world point; block = block coordinates (ordering). Top-level. */
public record CrewAssignSeat(int role, int bx, int by, int bz, double[] pos, boolean occupied, UUID reservedBy, long reservedUntil) {}
