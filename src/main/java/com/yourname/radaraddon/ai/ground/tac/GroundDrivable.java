package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L6: "can the hull stand here" for the firing-position search, answered by the GV-2 map ({@code GroundNavMap.clear8At ≥ clearNeed8};
 * an unbuilt chunk = false) in the game and the bench alike. Top-level interface.
 */
public interface GroundDrivable {
	boolean drivable(double x, double z);
}
