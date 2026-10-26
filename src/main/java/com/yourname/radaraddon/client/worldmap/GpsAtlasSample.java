package com.yourname.radaraddon.client.worldmap;

/** Server-observed public atlas sample, queued only for the current connection and dimension. */
public record GpsAtlasSample(int wx, int wz, int step, int argb, int y, int quality) {}
