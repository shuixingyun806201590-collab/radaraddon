package com.yourname.radaraddon.munition.terrain;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class AmmoChunkLease {
    final Map<UUID, Long> owners = new HashMap<>();
    boolean added;
    long lastAdded;
    int ticketRadius;
}
