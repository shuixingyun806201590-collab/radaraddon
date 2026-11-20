package com.yourname.radaraddon.limb;

/**
 * LIMB-14c (user 11-19 「这穿墙是无法解决了吗」): what a tentacle's IK steers its segments out of (LimbTentacleIK#solve). A point
 * in the limb's frame (blocks from the base block's corner; on a ship its shipyard) inside a solid block gives the way out:
 * {nx, ny, nz, depth} - the unit direction to the nearest open face of the block and how far that face is; a free point
 * gives null. Made by LimbTentacleClearance#solidFor (the world and the own hull); the offline IK test makes its own.
 * Top-level type.
 */
public interface LimbTentacleSolid {
	double[] out(double x, double y, double z);
}
