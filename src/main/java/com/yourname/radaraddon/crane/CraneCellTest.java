package com.yourname.radaraddon.crane;

/** RIG-7: is the block cell (x, y, z) solid (a collision shape) - CraneRopeSim.raise. Top-level type. */
@FunctionalInterface
public interface CraneCellTest {
	boolean solid(int x, int y, int z);
}
