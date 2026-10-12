package com.yourname.radaraddon.flight.prediction;

/** Protected by the service monitor; no per-projectile task/future allocation. */
final class PredictionSlot {
    PredictionRequest latest;
    PredictionResult result;
    long nextStartNanos,lastUseNanos;
    boolean pending;
}
