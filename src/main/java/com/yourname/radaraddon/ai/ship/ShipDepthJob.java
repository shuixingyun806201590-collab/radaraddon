package com.yourname.radaraddon.ai.ship;

/** One worker probe: the capture (world) it belongs to, the block column, and the answer (NaN = failed). Top-level class. */
final class ShipDepthJob {
	final int capture, x, z;
	volatile double height = Double.NaN;

	ShipDepthJob(int capture, int x, int z) {
		this.capture = capture;
		this.x = x;
		this.z = z;
	}
}
