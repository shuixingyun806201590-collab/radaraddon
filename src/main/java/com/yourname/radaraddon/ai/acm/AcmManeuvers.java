package com.yourname.radaraddon.ai.acm;

/** ACM shared contract: global maneuver hook registry. null = AcmBrain's own pursuit / crank. */
public final class AcmManeuvers {
	private static volatile AcmManeuverHook hook;

	private AcmManeuvers() {
	}

	public static void set(AcmManeuverHook h) {
		hook = h;
	}

	public static AcmManeuverHook get() {
		return hook;
	}
}
