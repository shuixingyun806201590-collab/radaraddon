package com.yourname.radaraddon.world;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class ChunkFreeFlightTable {
    final ConcurrentHashMap<UUID, ChunkFreeFlightEntry> entries = new ConcurrentHashMap<>();
    long overflow, contacts, forcedRemoval, missingSamples, visualPending, hitFailures;
}
