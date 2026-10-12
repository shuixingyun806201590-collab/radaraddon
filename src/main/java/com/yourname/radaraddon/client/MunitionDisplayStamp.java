package com.yourname.radaraddon.client;
/** A temporary tombstone prevents late snapshots from reviving removed presentation. */
record MunitionDisplayStamp(long generation, long serverTick, long clientTick) {}
