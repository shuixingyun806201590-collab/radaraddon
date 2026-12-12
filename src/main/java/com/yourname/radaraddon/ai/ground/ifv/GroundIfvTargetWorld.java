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
    int playerCursor;
}
