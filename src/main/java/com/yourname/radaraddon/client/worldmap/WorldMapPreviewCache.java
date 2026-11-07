package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.gps.GpsMapResponsePacket;

/** Predicted terrain is immutable within the connection epoch; keep payloads so evicted live tiles can be rebuilt. */
final class WorldMapPreviewCache {
    final GpsMapResponsePacket response;
    final long emptySamples;
    long queuedAt;
    WorldMapPreviewCache(GpsMapResponsePacket response) {
        this.response=response;
        long empty=0;
        for(int i=0;i<response.colors().length;i++)if(response.colors()[i]==0)empty|=1L<<i;
        emptySamples=empty;
    }
}
