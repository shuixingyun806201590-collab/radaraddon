package com.yourname.radaraddon.deadlystrike.v2;

/** Immutable flight envelope. Modules may not raise these limits. */
public final class DsAirframeProfile {
	public final DsAirframeKind kind;
	public final double maxSpeedMps;
	public final double maxPitchDeg;
	public final String controllerId;

	public DsAirframeProfile(DsAirframeKind kind, double maxSpeedMps, double maxPitchDeg, String controllerId) {
		if (kind == null) {
			throw new IllegalArgumentException("airframe");
		}
		if (!Double.isFinite(maxSpeedMps) || maxSpeedMps <= 0 || !Double.isFinite(maxPitchDeg) || maxPitchDeg <= 0) {
			throw new IllegalArgumentException("envelope");
		}
		this.kind = kind;
		this.maxSpeedMps = maxSpeedMps;
		this.maxPitchDeg = maxPitchDeg;
		this.controllerId = controllerId == null || controllerId.isBlank() ? "radaraddon:ship_steer" : controllerId;
	}

	public DsAirframeProfile copy() {
		return new DsAirframeProfile(kind, maxSpeedMps, maxPitchDeg, controllerId);
	}
}
