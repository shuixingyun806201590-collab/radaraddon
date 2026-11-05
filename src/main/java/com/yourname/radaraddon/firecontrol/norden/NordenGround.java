package com.yourname.radaraddon.firecontrol.norden;

/**
 * NB-1: ground height for the impact solver (top face of the ground column at x, z, blocks); NaN when unknown (the server
 * returns NaN for a column whose chunk is not loaded, and never loads it). Top-level type (used from the block-entity tick).
 */
@FunctionalInterface
public interface NordenGround {
    double at(double x, double z);
}
