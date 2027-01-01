package com.yourname.radaraddon.campaign;

/** A server-thread cursor only. No reference to a level, chunk, ticket or player. */
final class LoadedRoadTask {
    final long key;
    final long enqueued;
    int cursor;
    boolean road, edited, complete;
    LoadedRoadTask(long key, long now) { this.key=key; enqueued=now; }
}
