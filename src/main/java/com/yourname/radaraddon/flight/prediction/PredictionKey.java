package com.yourname.radaraddon.flight.prediction;

import java.util.Objects;
import java.util.UUID;

/** One key shared by HUD/map/AI for the same launch state. New world connection = new session. */
public record PredictionKey(UUID session, String dimension, UUID launch) {
    public PredictionKey { Objects.requireNonNull(session); Objects.requireNonNull(dimension); Objects.requireNonNull(launch); }
}
