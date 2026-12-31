package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.HitMarkerPacket;

/** Marker lifetime, hit debounce and enemy kill sounds run on independent clocks. */
final class HitMarkerState {
    static final long SPACING_MS = 64;
    static final int MAX_PENDING = 32;
    private static final long BURST_MS = 150;
    private long start, lastHit, lastWarning, lastKill, nextKill;
    private int step;
    private byte kind;
    private boolean visible;

    HitMarkerState() { clear(); }

    void clear() {
        visible = false;
        kind = HitMarkerPacket.HIT;
        lastHit = lastWarning = lastKill = Long.MIN_VALUE;
        nextKill = 0;
        step = 0;
    }

    void show(byte event, long now) {
        if (active(now)) {
            if ((event == HitMarkerPacket.HIT || event == HitMarkerPacket.VEHICLE_HIT
                    || event == HitMarkerPacket.VEHICLE_AIR_HIT)
                    && (kill() || kind == HitMarkerPacket.FRIENDLY_HIT)) return;
            // A mixed burst must not wipe a friendly-kill warning before it reaches a frame.
            if (kind == HitMarkerPacket.FRIENDLY_KILL && event != HitMarkerPacket.FRIENDLY_KILL
                    && now - start <= BURST_MS) return;
        }
        kind = event;
        start = now;
        visible = true;
    }

    static boolean enemyKill(byte event) {
        return event == HitMarkerPacket.KILL || event == HitMarkerPacket.HEADSHOT_KILL;
    }

    boolean allowSound(byte event, long now) {
        if (enemyKill(event) || event == HitMarkerPacket.FRIENDLY_KILL) return true;
        boolean warning = event == HitMarkerPacket.FRIENDLY_HIT;
        long last = warning ? lastWarning : lastHit;
        if (last != Long.MIN_VALUE && now >= last && now - last < 50) return false;
        if (warning) lastWarning = now;
        else lastHit = now;
        return true;
    }

    /** Only enemy kills reserve slots. Determine pitch from arrival time, not queued playback time. */
    long scheduleKill(long now) {
        if (lastKill != Long.MIN_VALUE && now >= lastKill && now - lastKill <= BURST_MS)
            step = Math.min(step + 1, 8);
        else step = 0;
        lastKill = now;
        long delay = Math.max(0, nextKill - now);
        if (delay >= MAX_PENDING * SPACING_MS) return -1; // bound the audible backlog after very large bursts
        nextKill = now + delay + SPACING_MS;
        return delay;
    }

    float killPitch() { return (float)Math.pow(2, Math.min(5, step * .65) / 12); }

    boolean kill() { return enemyKill(kind) || kind == HitMarkerPacket.FRIENDLY_KILL; }
    int color() {
        return switch (kind) {
            case HitMarkerPacket.KILL -> 0xED2039;
            case HitMarkerPacket.HEADSHOT_KILL -> 0xFF7542;
            case HitMarkerPacket.FRIENDLY_HIT -> 0xD98A2B;
            case HitMarkerPacket.FRIENDLY_KILL -> 0x82ADC8;
            default -> 0xFFFFFF;
        };
    }

    boolean active(long now) {
        if (now < start || now - start >= (kill() ? 360 : 180)) visible = false;
        return visible;
    }

    private static float smooth(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    float scale(long now) {
        if (!enemyKill(kind)) return 1;
        float t = (now - start) / 100f;
        return t < .7f ? 1.35f - .38f * smooth(t / .7f) : .97f + .03f * smooth((t - .7f) / .3f);
    }

    float alpha(long now) {
        return smooth(((kill() ? 360 : 180) - (now - start)) / (kill() ? 140f : 90f));
    }
}
