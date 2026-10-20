package com.yourname.radaraddon.deadlystrike.v2;

import java.util.List;

/** Keys that belong to one sortie. A reusable hull must not keep them. */
public final class DsHullSanitizer {
	public static final List<String> TRANSIENT_KEYS = List.of("dsBrainV2Runtime", "dsDeploy", "dsV2Ground", "dsV2Air", "dsV2BombLeft", "dsV2BombCool",
            "ftr_phase", "ftr_left", "ftr_lock", "ftr_assess", "ftr_sign", "ftr_tgt", "ftr_tx", "ftr_ty", "ftr_tz",
            "ftr_en", "ftr_chaff", "ftr_far", "ftr_foxn");

	private DsHullSanitizer() {
	}
}
