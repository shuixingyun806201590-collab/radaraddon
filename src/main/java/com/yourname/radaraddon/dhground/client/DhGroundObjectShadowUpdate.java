package com.yourname.radaraddon.dhground.client;

/** Bounded upload rectangle; coordinates and every sample carry absolute integer cell identity. */
record DhGroundObjectShadowUpdate(int x, int z, int width, int height, int[] pixels) {}
