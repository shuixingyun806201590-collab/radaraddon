package com.yourname.radaraddon.sensor;

/** Display-field hold slot. Top-level: never nest on tick/EventBus types. */
public final class SensorHeldSpan {
    public final RadarSpan span;
    public final long atTick;

    public SensorHeldSpan(RadarSpan span, long atTick) {
        this.span = span;
        this.atTick = atTick;
    }
}
