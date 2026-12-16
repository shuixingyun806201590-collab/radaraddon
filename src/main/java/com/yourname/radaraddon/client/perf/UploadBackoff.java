package com.yourname.radaraddon.client.perf;

/** Only dynamic UI-sized writes. Re-evaluate after a short lease, and release
 * early if ordinary uploads are stalling too (likely a wider pipeline stall). */
public final class UploadBackoff {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableUploadBackoff");
    private static long until, quietUntil;
    private static final long[] retryNamed = new long[18];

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
        if (OFF || bytes <= 0 || bytes > 131072 || ns < 12_000_000L) return;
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
