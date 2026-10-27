package com.yourname.radaraddon.client.observer.replay;

/** Worker-only cache address, ordered coarse-first and then near the requested centre. */
record ReplayMapTileRequest(int lod, int x, int z, double distance) {
    String key() { return lod + "_" + x + "_" + z; }
}
