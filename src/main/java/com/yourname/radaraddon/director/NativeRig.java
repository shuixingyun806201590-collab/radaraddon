package com.yourname.radaraddon.director;

import java.util.Map;
import java.util.UUID;

/** One tick of the subscribed rigs in an integrated recording. */
public record NativeRig(long tick, Map<Long,NativePose> hulls, Map<UUID,NativePose> joints) {}
