package com.yourname.radaraddon.ai.acm;

import java.util.List;

/**
 * ACM shared contract: movement plug-in for BVR-intercept / WVR phases (A3/A4 maneuver work).
 * Never called during missile defense. Only the direction/speed of the returned command is used;
 * fire and decoy stay with the brain's fire control. All speeds in and out are blocks/TICK ({@link AcmUnits}).
 */
public interface AcmManeuverHook {
	AcmCommand maneuver(AcmSelf self, AcmContact target, List<AcmContact> contacts, AcmThreatView threat,
			AcmCommand proposed);
}
