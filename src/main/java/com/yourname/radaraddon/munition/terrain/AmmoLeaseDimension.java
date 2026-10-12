package com.yourname.radaraddon.munition.terrain;

import java.util.LinkedHashMap;

final class AmmoLeaseDimension {
    final LinkedHashMap<AmmoLeaseKey, AmmoChunkLease> leases = new LinkedHashMap<>();
    long tick = Long.MIN_VALUE;
    int adds;
    int renews;
    long rejected;
}
