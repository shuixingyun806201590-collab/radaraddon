package com.yourname.radaraddon.audio;

/** Re-sample geometry only. Timers, TTL and throttle smoothing stay on the simulation tick. */
public interface FrameSound {
    void sampleFrame(float partialTick);
}
