package com.yourname.radaraddon.eventveh;

/** Ground contact must be steady for one second before the ten-second service window. */
final class EventStopwatch {
    private int stationary;
    int advance(boolean grounded) {
        stationary = grounded ? Math.min(220,stationary+1) : 0;
        return progress();
    }
    int progress() { return Math.max(0,stationary-20); }
}
