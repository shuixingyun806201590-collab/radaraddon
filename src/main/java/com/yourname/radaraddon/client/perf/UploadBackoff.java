package com.yourname.radaraddon.client.perf;

/** Only dynamic UI-sized writes. Re-evaluate after a short lease, and release
 * early if ordinary uploads are stalling too (likely a wider pipeline stall). */
public final class UploadBackoff {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableUploadBackoff");
    private static long until, quietUntil;
    private static final long[] retryNamed = new long[18];
    // Only opportunistic on already eligible, warmed quad batches. Back off
    // from a slow allocation path without changing any GL buffer ownership.
    private static final long[] preferMappedUntil = new long[18];
    private static final long[] mappedQuietUntil = new long[18];
    private static final boolean NO_MAPPED_RETRY = Boolean.getBoolean("radaraddon.disableMappedRetry");
    private static int mappedRetries;

    static boolean preferMapped(int bytes) {
        if (OFF || NO_MAPPED_RETRY || bytes < 1024 || bytes > 131072 || preferMappedUntil[bucket(bytes)] == 0) return false;
        return mappedAt(bytes, System.nanoTime());
    }

    static boolean mappedAt(int bytes, long now) {
        if (OFF || NO_MAPPED_RETRY || bytes < 1024 || bytes > 131072) return false;
        int i = bucket(bytes);
        if (preferMappedUntil[i] != 0 && now - preferMappedUntil[i] < 0) return true;
        preferMappedUntil[i] = 0;
        return false;
    }

    static void mappedResult(int bytes, boolean success, long elapsed, long now) {
        if (bytes < 1024 || bytes > 131072) return;
        if (success) mappedRetries++;
        if (!success || elapsed >= 1_000_000L) {
            int i = bucket(bytes);
            preferMappedUntil[i] = 0;
            mappedQuietUntil[i] = now + 500_000_000L;
        }
    }

    static int drainMapped() {
        int value = mappedRetries;
        mappedRetries = 0;
        return value;
    }

    private static int bucket(int bytes) {
        return Math.max(0, 25 - Integer.numberOfLeadingZeros(bytes));
    }

    static boolean preferNamed(int bytes, long now) {
        if (OFF || bytes <= 0 || bytes > 131072 || (until != 0 && now < until)) return false;
        long retry = retryNamed[bucket(bytes)];
        return retry != 0 && now < retry && (quietUntil == 0 || now >= quietUntil);
    }

    public static boolean choose(UploadTuner.Lane lane, int bytes, long now) {
        return !avoid(bytes, now) && lane.choose(preferNamed(bytes, now));
    }
    private static int bypasses;
    private UploadBackoff() {}

    public static boolean avoid(int bytes, long now) {
        if (OFF || bytes <= 0 || bytes > 131072 || until == 0 || now - until >= 0) return false;
        bypasses++;
        return true;
    }

    public static void observe(int bytes, boolean named, long ns, long now) {
        if (OFF || bytes <= 0 || bytes > 131072 || ns < 2_000_000L) return;
        if (!NO_MAPPED_RETRY && bytes >= 1024) {
            int i = bucket(bytes);
            if (mappedQuietUntil[i] == 0 || now - mappedQuietUntil[i] >= 0)
                preferMappedUntil[i] = now + 400_000_000L;
        }
        if (ns < 12_000_000L) return;
        if (quietUntil != 0 && now < quietUntil) return;
        if (named ? preferNamed(bytes, now) : (until != 0 && now < until)) {
            // Both paths blocked. Leave the normal tuner alone for two seconds.
            until = 0;
            quietUntil = now + 2_000_000_000L;
            java.util.Arrays.fill(retryNamed, 0L);
        } else if (named) {
            until = now + 2_000_000_000L;
        } else {
            retryNamed[bucket(bytes)] = now + 250_000_000L;
        }
    }

    static int drain() {
        int value = bypasses;
        bypasses = 0;
        return value;
    }
}
