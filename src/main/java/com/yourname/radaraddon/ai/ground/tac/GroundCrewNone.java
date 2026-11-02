package com.yourname.radaraddon.ai.ground.tac;

/** GV-11: {@link GroundCrewPort#NONE} — always healthy, never hit, no smoke, no repair (GV-4 behaviour). Top-level class. */
public final class GroundCrewNone implements GroundCrewPort {
	@Override
	public double hp() {
		return 1.0;
	}

	@Override
	public long lastHitTick() {
		return Long.MIN_VALUE;
	}

	@Override
	public double hitBearing() {
		return Double.NaN;
	}

	@Override
	public boolean canRepair() {
		return false;
	}

	@Override
	public boolean smoke(double heading) {
		return false;
	}

	@Override
	public void repaired() {
	}
}
