package com.yourname.radaraddon.deadlystrike.learn;

import java.util.HashMap;
import java.util.Map;

/** Guarded by DsLearnPilot's monitor; retired barriers expire after their tick. */
final class DsLearnSession {
	final Map<Long, DsLearnLease> active = new HashMap<>();
	final Map<Long, Long> retired = new HashMap<>();
	long tick = -1;
    int generation;
}
