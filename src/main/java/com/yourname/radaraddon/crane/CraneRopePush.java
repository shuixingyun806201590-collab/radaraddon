package com.yourname.radaraddon.crane;

/**
 * RIG-7: how far a drawn rope node must move along the push direction to leave solid blocks (0 when it is in none) -
 * CraneRopeSim.collide. Visual only. Top-level type.
 */
@FunctionalInterface
public interface CraneRopePush {
	double lift(double x, double y, double z);
}
