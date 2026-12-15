package com.yourname.radaraddon.limb;

/** Server game time. Silent input expires even if the release packet is lost. */
public final class LimbToolInput {
    private long pressedUntil, resumeAt;

    public void press(long now) {
        pressedUntil=now+6;
        resumeAt=pressedUntil+60;
    }

    public void release(long now) {
        if (!down(now)) return;
        pressedUntil=0;
        resumeAt=now+60;
    }

    public boolean down(long now) { return now<pressedUntil; }
    public boolean hold(long now) { return !down(now) && now<resumeAt; }
    public void reset() { pressedUntil=resumeAt=0; }
}
