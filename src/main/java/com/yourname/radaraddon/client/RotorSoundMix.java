package com.yourname.radaraddon.client;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

/** One count per ship, rebuilt each tick and bounded by the mixer's ordinary voice budget. */
final class RotorSoundMix {
    // At nominal range this single source matches the combined level of the three loops.
    static final float ENGINE_LOOP = .26f;
    // Bring the loop up during ignition. Close the throttle faster than the mechanical coast-down.
    static float bed(float speed,float throttle,boolean on) {
        float envelope=on ? (float)Math.sqrt(speed) : speed*speed;
        return envelope*(.56f+.44f*throttle);
    }
    private static final int MAX_SHIPS = 1408;
    private final Long2IntOpenHashMap counts = new Long2IntOpenHashMap();
    private long listener;
    private float volume = 1;

    void reset(long passengerShip, float multiplier) {
        counts.clear();
        listener = passengerShip;
        volume = multiplier;
    }

    void addRotor(long ship) {
        if (ship > 0 && (counts.size() < MAX_SHIPS || counts.containsKey(ship))) counts.addTo(ship, 1);
    }

    float gain(long ship) {
        if (ship <= 0) return volume;
        float base = listener == ship ? volume * .65f : volume;
        return (float)(base / Math.sqrt(Math.max(1, counts.get(ship))));
    }
}
