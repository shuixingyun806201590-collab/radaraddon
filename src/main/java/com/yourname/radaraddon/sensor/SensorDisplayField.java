package com.yourname.radaraddon.sensor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Server-authoritative display: clutter afterglow decays; target spans hard-hold ~3s (no fade trail).
 */
public final class SensorDisplayField {
    /** ~4s at 20 tps. Named hold-ms historically; clock is game ticks. */
    public static final long SPAN_HOLD_TICKS = 80L;
    public static final long SPAN_HOLD_MS = SPAN_HOLD_TICKS;
    private static final float CLUTTER_DECAY = 0.82f;

    private final Map<Long, SensorHeldSpan> spans = new LinkedHashMap<>();
    private float[] clutter = new float[ClutterSample.AZ_BINS * ClutterSample.RNG_BINS];

    public RadarFrame merge(RadarFrame fresh, long nowTick) {
        if (fresh == null) fresh = RadarFrame.empty();
        for (int i = 0; i < clutter.length; i++) clutter[i] *= CLUTTER_DECAY;
        for (ClutterSample c : fresh.clutter) {
            int idx = c.az() * ClutterSample.RNG_BINS + c.rng();
            if (idx >= 0 && idx < clutter.length) {
                clutter[idx] = Math.max(clutter[idx], c.pwr() / 255f);
            }
        }
        for (RadarSpan s : fresh.spans) {
            SensorHeldSpan old = spans.get(s.shipId);
            if (old == null) {
                spans.put(s.shipId, new SensorHeldSpan(s, nowTick));
                continue;
            }
            float cum = (float) (1.0 - (1.0 - old.span.pd) * (1.0 - s.pd));
            if (cum > 1f) cum = 1f;
            boolean pass = s.pdPass || s.friend || cum >= 0.45f;
            spans.put(s.shipId, new SensorHeldSpan(s.integrated(cum, pass), nowTick));
        }
        Iterator<Map.Entry<Long, SensorHeldSpan>> it = spans.entrySet().iterator();
        while (it.hasNext()) {
            SensorHeldSpan h = it.next().getValue();
            if (nowTick - h.atTick > SPAN_HOLD_TICKS) it.remove();
        }
        List<RadarSpan> out = new ArrayList<>(spans.size());
        for (SensorHeldSpan h : spans.values()) out.add(h.span);
        List<ClutterSample> clutOut = new ArrayList<>();
        for (int a = 0; a < ClutterSample.AZ_BINS; a++) {
            for (int r = 0; r < ClutterSample.RNG_BINS; r++) {
                float p = clutter[a * ClutterSample.RNG_BINS + r];
                if (p < 0.03f) continue;
                clutOut.add(new ClutterSample(a, r, (int) (p * 255)));
            }
        }
        return new RadarFrame(out, clutOut, fresh.quality, fresh.illuminates, fresh.jam);
    }

    public void clear() {
        spans.clear();
        clutter = new float[ClutterSample.AZ_BINS * ClutterSample.RNG_BINS];
    }
}
