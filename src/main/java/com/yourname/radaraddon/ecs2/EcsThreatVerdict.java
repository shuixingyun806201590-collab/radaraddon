package com.yourname.radaraddon.ecs2;

/** Classifier result. {@code fromTable} is false when only the name fallback matched. */
public record EcsThreatVerdict(EcsThreatClass cls, boolean fromTable) {}
