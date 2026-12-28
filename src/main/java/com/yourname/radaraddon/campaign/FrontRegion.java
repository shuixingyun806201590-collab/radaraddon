package com.yourname.radaraddon.campaign;

/** Read-only map sample. Advance is the net number of non-urban control cells changed by this pool. */
public record FrontRegion(int town, int x, int z, int supply, int reserve, int advance, int suppressedSeconds) {}
