package com.yourname.radaraddon.deadlystrike.learn;

/** One exact applied-result sample. Units are never added across health, blocks and mass fractions. */
public record DsShotEffect(String victim, String unit, double applied, long tick, boolean killed) {
    public DsShotEffect {
        if (victim == null || victim.isBlank() || victim.length() > 80 || tick < 0
                || !Double.isFinite(applied) || applied <= 0
                || !("HEALTH".equals(unit) || "BLOCKS".equals(unit) || "MASS_FRACTION".equals(unit)))
            throw new IllegalArgumentException("shot effect");
    }
}
