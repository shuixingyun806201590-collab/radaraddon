package com.yourname.radaraddon.vs2;

import java.util.HashSet;
import java.util.Set;

/** Server-thread custody of one AI hull; never persisted into a save. */
final class AiBodyLease {
    final Set<Long> chunks = new HashSet<>();
    long seen;
    long renewed = Long.MIN_VALUE;
}
