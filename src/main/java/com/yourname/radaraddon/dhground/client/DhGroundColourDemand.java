package com.yourname.radaraddon.dhground.client;

import java.util.Set;

/** Paired immutable-by-ownership demand snapshot; producer never mutates the sets. */
record DhGroundColourDemand(Set<Long> wanted,Set<Long> standIns) {
    boolean needs(long key) { return wanted.contains(key)||standIns.contains(key); }
}
