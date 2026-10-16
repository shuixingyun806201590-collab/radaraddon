package com.yourname.radaraddon.sensor;

import java.util.Collections;
import java.util.List;

public final class RadarFrame {
    public final List<RadarSpan> spans;
    public final List<ClutterSample> clutter;
    public final SensorQuality quality;
    public final List<IlluminatePulse> illuminates;
    public final RadarJamVerdict jam;

    public RadarFrame(List<RadarSpan> spans, List<ClutterSample> clutter, SensorQuality quality,
                      List<IlluminatePulse> illuminates) {
        this(spans, clutter, quality, illuminates, RadarJamVerdict.NONE);
    }

    public RadarFrame(List<RadarSpan> spans, List<ClutterSample> clutter, SensorQuality quality,
                      List<IlluminatePulse> illuminates, RadarJamVerdict jam) {
        this.spans = spans != null ? spans : List.of();
        this.clutter = clutter != null ? clutter : List.of();
        this.quality = quality != null ? quality : SensorQuality.empty();
        this.illuminates = illuminates != null ? illuminates : List.of();
        this.jam = jam != null ? jam : RadarJamVerdict.NONE;
    }

    public static RadarFrame empty() {
        return new RadarFrame(List.of(), List.of(), SensorQuality.empty(), List.of());
    }

    public RadarSpan spanOf(long shipId) {
        for (RadarSpan s : spans) {
            if (s.shipId == shipId) return s;
        }
        return null;
    }

    public List<RadarSpan> spansView() {
        return Collections.unmodifiableList(spans);
    }
}
