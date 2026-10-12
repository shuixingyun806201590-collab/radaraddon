package com.yourname.radaraddon.munition.terrain;

/** One noise column. Must not close over a level. {@link Integer#MIN_VALUE} means refused. */
public interface AmmoHeightColumn {
    int sample(int blockX, int blockZ);
}
