package com.yourname.radaraddon.network;

import com.yourname.radaraddon.sensor.ClutterSample;
import com.yourname.radaraddon.sensor.RadarSpan;

import java.util.List;

/** Top-level: packet decode must not use SensorFieldWire$Parsed (Forge MCL CNF). */
public final class SensorFieldParsed {
    public final List<RadarSpan> spans;
    public final List<ClutterSample> clutter;
    public final boolean budgetExhausted;
    public final boolean lookDown;
    public final boolean raining;
    public final boolean ducting;
    public final boolean thunderNoise;

    public SensorFieldParsed(List<RadarSpan> spans, List<ClutterSample> clutter,
            boolean budgetExhausted, boolean lookDown) {
        this(spans, clutter, budgetExhausted, lookDown, false, false, false);
    }

    public SensorFieldParsed(List<RadarSpan> spans, List<ClutterSample> clutter,
            boolean budgetExhausted, boolean lookDown,
            boolean raining, boolean ducting, boolean thunderNoise) {
        this.spans = spans;
        this.clutter = clutter;
        this.budgetExhausted = budgetExhausted;
        this.lookDown = lookDown;
        this.raining = raining;
        this.ducting = ducting;
        this.thunderNoise = thunderNoise;
    }
}
