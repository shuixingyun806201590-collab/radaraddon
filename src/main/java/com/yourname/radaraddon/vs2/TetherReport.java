package com.yourname.radaraddon.vs2;

/**
 * GRP-1: what the computing ship's physics step last saw of a rope (physics thread writes, main thread reads): tension and
 * its cap (N), end distance, the rope length the step used and its effective (slipped) length (m), both end points in
 * the world, the step's cost (µs), when.
 * Immutable. Top-level class.
 */
public record TetherReport(double tension, double tcap, double distance, double baseLength, double effectiveLength, double ax, double ay, double az,
		double bx, double by, double bz, double micros, long nanos) {}
