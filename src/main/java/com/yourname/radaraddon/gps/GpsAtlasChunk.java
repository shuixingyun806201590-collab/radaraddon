package com.yourname.radaraddon.gps;
/** Shared progress prevents overlapping players from resampling the same columns independently. */
final class GpsAtlasChunk{int column;long completedAt=Long.MIN_VALUE;}
