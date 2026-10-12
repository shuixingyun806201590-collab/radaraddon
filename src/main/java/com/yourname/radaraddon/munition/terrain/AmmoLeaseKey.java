package com.yourname.radaraddon.munition.terrain;

record AmmoLeaseKey(long chunk, LeasePurpose purpose) implements Comparable<AmmoLeaseKey> {
    @Override public int compareTo(AmmoLeaseKey other) {
        int c = Long.compare(chunk, other.chunk);
        return c != 0 ? c : purpose.compareTo(other.purpose);
    }
}
