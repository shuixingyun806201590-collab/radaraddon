package com.yourname.radaraddon.ai.ground.ifv;

import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** World-owned extension state; ServerLevel identity prevents a new save from reusing the old save's providers. */
final class GroundIfvTargetWorld {
    final Map<String, GroundIfvTargetProvider> providers = new LinkedHashMap<>();
    final Set<String> failed = new HashSet<>();
    final GroundIfvTargetRef[] scratch = new GroundIfvTargetRef[GroundIfvTargets.MAX_CANDIDATES];
    String[] order = new String[0];
    final long[] hulls = new long[128];
    final GroundIfvTargetRef[] checked = new GroundIfvTargetRef[GroundIfvTargets.MAX_PROVIDERS * GroundIfvTargets.MAX_CANDIDATES];
    // Bounded cursors only, never cached ownership. A hash collision just advances the next scan.
    final int[] hullCursor = new int[256], nextBucket = new int[256];
    int playerCursor;
}
