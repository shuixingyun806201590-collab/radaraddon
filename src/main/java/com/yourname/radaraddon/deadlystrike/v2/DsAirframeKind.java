package com.yourname.radaraddon.deadlystrike.v2;

/** Physical airframe. Bombing and dogfight are tasks, not a guessed type. */
public enum DsAirframeKind {
	FIXED_WING,
	ROTORCRAFT,
	SURFACE;

	public static DsAirframeKind parse(String name) {
		if (name == null || name.isBlank()) {
			return null;
		}
		try {
			return valueOf(name.trim());
		} catch (IllegalArgumentException ex) {
			return null;
		}
	}
}
