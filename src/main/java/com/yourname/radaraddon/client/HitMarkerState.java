package com.yourname.radaraddon.client;

/** Independent real-time clocks for the centre marker and the ordinary confirmation sound. */
final class HitMarkerState {
    private long start, lastSound;
    private boolean visible, kill, sounded;

    void clear() {
        visible = kill = sounded = false;
    }

    void show(boolean directKill, long now) {
        if (!directKill && kill && active(now)) return;
        kill = directKill;
        start = now;
        visible = true;
    }

    boolean allowSound(boolean directKill, long now) {
        if (directKill) return true;
        if (sounded && now >= lastSound && now - lastSound < 50) return false;
        lastSound = now;
        sounded = true;
        return true;
    }

    boolean kill() { return kill; }

    boolean active(long now) {
        if (now < start || now - start >= (kill ? 360 : 180)) visible = false;
        return visible;
    }

    private static float smooth(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    float scale(long now) {
        return 1 + (kill ? .38f : .15f) * (1 - smooth((now - start) / (kill ? 50f : 30f)));
    }

    float alpha(long now) {
        return smooth(((kill ? 360 : 180) - (now - start)) / (kill ? 140f : 90f));
    }
}
