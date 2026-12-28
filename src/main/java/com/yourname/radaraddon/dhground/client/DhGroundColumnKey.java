package com.yourname.radaraddon.dhground.client;

/** Packets can outlive their dimension. A retry of one source cannot replace the other. */
record DhGroundColumnKey(int world, int x, int z, byte from) {}
