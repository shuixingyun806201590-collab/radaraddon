package com.yourname.radaraddon.worldgen.continent;

/** Temporary deterministic lake site before the native terrain samples supply its water level. */
final class ContinentLakePlan {
	final int cell;
	final ContinentLake shape;
	ContinentLakePlan(int cell, ContinentLake shape) { this.cell = cell; this.shape = shape; }
}
