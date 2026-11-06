package com.yourname.radaraddon.observer.record;

/** A hull's roster name and facing (0..5), read once per recording (OBS-07). Top-level record. */
public record ReplayRecordLabel(String name, int facing) {
}
