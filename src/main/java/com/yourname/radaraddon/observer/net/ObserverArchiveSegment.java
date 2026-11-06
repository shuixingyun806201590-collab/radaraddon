package com.yourname.radaraddon.observer.net;

/** One listed segment of a server recording (OBS-07). Top-level record (network field type). */
public record ObserverArchiveSegment(String dimension, int index, String file, long bytes, long startMs, long durationMs) {
    public static final int MAX_DIMENSION = 128, MAX_FILE = 160;

    public boolean valid() {
        return dimension != null && !dimension.isEmpty() && dimension.length() <= MAX_DIMENSION && file != null && !file.isEmpty()
                && file.length() <= MAX_FILE && index >= 0 && index < 100_000 && bytes >= 0
                && bytes <= ObserverArchiveChunkPacket.MAX_TOTAL && startMs >= 0 && durationMs >= 0 && startMs <= 86_400_000L && durationMs <= 86_400_000L;
    }
}
