package com.yourname.radaraddon.client.observer.replay;

/** Position relative to the captured minimum block; SNBT contains block state only, never block entity NBT. */
public record ReplayBlock(int x, int y, int z, String state) {}
