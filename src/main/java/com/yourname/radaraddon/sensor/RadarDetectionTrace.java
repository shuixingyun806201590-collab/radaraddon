package com.yourname.radaraddon.sensor;

import java.util.Locale;

/** Opt-in, one-target diagnostics attached to an actual query. Never logs or starts a query. */
public final class RadarDetectionTrace {
    public final long targetId;
    public long worldTick;
    public boolean matched;
    public boolean hasSpan;
    public boolean pdPass;
    /** The existing airborne list gate, distinct from the kernel's probabilistic pdPass flag. */
    public boolean airborneAccepted;
    public String reason = "notInSnapshot";
    public double range = Double.NaN;
    public double az = Double.NaN;
    public double el = Double.NaN;
    public double sigma = Double.NaN;
    public double snr = Double.NaN;
    public double threshold = Double.NaN;
    public double pd = Double.NaN;
    public double preEnvironmentSnr = Double.NaN;
    public double margin = Double.NaN;
    public double jamNoise;
    public boolean burnRecovered;
    public double positionErrorMeters, velocityErrorMps;

    /** Filled by the platform after the kernel, without performing another sensor query. */
    public String stage = "input";
    public boolean typeFiltered;
    public boolean tracked;
    public boolean sent;

    public RadarDetectionTrace(long targetId) {
        this.targetId = targetId;
    }

    public void reset(long tick) {
        worldTick = tick;
        matched = false;
        hasSpan = false;
        pdPass = false;
        airborneAccepted = false;
        reason = "notInSnapshot";
        range = az = el = sigma = snr = threshold = pd = Double.NaN;
        preEnvironmentSnr = margin = Double.NaN;
        jamNoise = positionErrorMeters = velocityErrorMps = 0.0;
        burnRecovered = false;
        stage = "input";
        typeFiltered = tracked = sent = false;
    }

    /** Formatting allocates only when an explicitly enabled diagnostic consumer requests it. */
    public String summary() {
        return String.format(Locale.ROOT,
                "id=%d tick=%d input=%s gate=%s R=%.1f az=%.1f el=%.1f sigma=%.4f snr=%.4f threshold=%.4f pd=%.3f pass=%s span=%s list=%s stage=%s typeFilter=%s track=%s sent=%s rawSnr=%.4f margin=%.4f J/N=%.4f recovered=%s posErr=%.1f velErr=%.2f",
                targetId, worldTick, matched, reason, range, az, el, sigma, snr, threshold, pd,
                pdPass, hasSpan, airborneAccepted, stage, typeFiltered, tracked, sent,
                preEnvironmentSnr, margin, jamNoise, burnRecovered, positionErrorMeters, velocityErrorMps);
    }
}
