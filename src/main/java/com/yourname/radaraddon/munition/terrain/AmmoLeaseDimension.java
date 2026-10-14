package com.yourname.radaraddon.munition.terrain;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.UUID;

final class AmmoLeaseDimension {
    final LinkedHashMap<AmmoLeaseKey, AmmoChunkLease> leases = new LinkedHashMap<>();
    final HashMap<UUID, HashSet<AmmoLeaseKey>> byOwner = new HashMap<>();
    long tick = Long.MIN_VALUE;
    int adds;
    int drops;
    int renews;
    long rejected;
}
