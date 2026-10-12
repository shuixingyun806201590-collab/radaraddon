package com.yourname.radaraddon.client;

/** EventBusSubscriber must not nest records (Forge MCL CNF). */
public final class RwrAudioSnap {
    public final RwrBand band;
    public final long untilMs;

    public RwrAudioSnap(RwrBand band, long untilMs) {
        this.band = band;
        this.untilMs = untilMs;
    }
}
