package com.yourname.radaraddon.client.perf;

/** Only dynamic UI-sized writes. Re-evaluate after a short lease, and release
 * early if ordinary uploads are stalling too (likely a wider pipeline stall). */
public final class UploadBackoff {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableUploadBackoff");
    private static long until;
    private static int bypasses;
    private UploadBackoff() {}

    public static boolean avoid(int bytes, long now) {
        if (OFF || bytes <= 0 || bytes > 131072 || until == 0 || now - until >= 0) return false;
        bypasses++;
        return true;
    }

    public static void observe(int bytes, boolean named, long ns, long now) {
        if (OFF || bytes <= 0 || bytes > 131072 || ns < 12_000_000L) return;
        until = named ? now + 2_000_000_000L : 0;
    }

    static int drain() {
        int value = bypasses;
        bypasses = 0;
        return value;
    }
}
