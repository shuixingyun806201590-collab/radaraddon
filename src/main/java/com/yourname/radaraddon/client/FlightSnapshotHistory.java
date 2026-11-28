package com.yourname.radaraddon.client;

/** Short history of immutable presentation snapshots. A twelve-tick buffer can span twelve one-tick updates. */
final class FlightSnapshotHistory<T> {
    private static final int CAPACITY = 16;
    private final long[] ticks = new long[CAPACITY];
    private final Object[] samples = new Object[CAPACITY];
    private int newest = -1;
    private int count;

    void add(long tick, T sample) {
        newest = next(newest);
        ticks[newest] = tick;
        samples[newest] = sample;
        count = Math.min(count + 1, CAPACITY);
    }

    void reset() { newest = -1; count = 0; }

    /** Caller has added at least one sample. Before recorded history, return the oldest sample. */
    int floor(double tick) {
        int i = newest;
        for (int n = 1; n < count && ticks[i] > tick; n++) i = (i - 1) & (CAPACITY - 1);
        return i;
    }

    int next(int index) { return (index + 1) & (CAPACITY - 1); }
    int newest() { return newest; }
    long tick(int index) { return ticks[index]; }
    @SuppressWarnings("unchecked")
    T get(int index) { return (T)samples[index]; }
}
