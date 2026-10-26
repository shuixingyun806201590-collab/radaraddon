package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.gps.GpsMapResponsePacket;

/** Predicted terrain is immutable within the connection epoch; keep payloads so evicted live tiles can be rebuilt. */
final class WorldMapPreviewCache {
    final GpsMapResponsePacket response;
    long queuedAt;
    WorldMapPreviewCache(GpsMapResponsePacket response) { this.response = response; }
}
