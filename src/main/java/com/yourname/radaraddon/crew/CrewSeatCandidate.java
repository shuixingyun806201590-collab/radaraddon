package com.yourname.radaraddon.crew;

/** CREW-P1: a same-id seat found loaded elsewhere: its world point and whether a seat entity already sits on it. Top-level. */
public record CrewSeatCandidate(double[] world, boolean taken) {}
