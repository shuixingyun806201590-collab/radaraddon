package com.yourname.radaraddon.ai.ship;

/**
 * One worker probe: the capture (world) it belongs to, the block column, what is asked (SEA_FLOOR: OCEAN_FLOOR_WG for the ship chart;
 * AIR: WORLD_SURFACE_WG for AirHeightAhead, PERF-2b) and the answer (NaN = failed). Top-level class.
 */
final class ShipDepthJob {
	static final int SEA_FLOOR = 0, AIR = 1;
	final int capture, x, z, kind;
	volatile double height = Double.NaN;

	ShipDepthJob(int capture, int x, int z) {
		this(capture, x, z, SEA_FLOOR);
	}

	ShipDepthJob(int capture, int x, int z, int kind) {
		this.capture = capture;
		this.x = x;
		this.z = z;
		this.kind = kind;
	}
}
