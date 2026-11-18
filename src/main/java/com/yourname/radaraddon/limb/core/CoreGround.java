package com.yourname.radaraddon.limb.core;

/**
 * LIMB-7a: the ground under the walker: the top of world column (x, z) (blocks; the game reads only loaded chunks, an
 * unknown column answers NaN). Top-level interface.
 */
public interface CoreGround {
	double top(int x, int z);
}
