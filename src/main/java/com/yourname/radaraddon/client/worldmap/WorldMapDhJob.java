package com.yourname.radaraddon.client.worldmap;
final class WorldMapDhJob {
    final WorldMapDhKey key;final WorldMapDhSource source;final long created;
    volatile boolean cancelled;long readyAt;
    WorldMapDhJob(WorldMapDhKey key,WorldMapDhSource source,long created){this.key=key;this.source=source;this.created=created;}
}
