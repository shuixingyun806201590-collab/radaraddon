package com.yourname.radaraddon.destruction;

/** Runtime state ids never cross a save boundary. Detached rows are safe for the ordering worker. */
record TerrainRestoreCell(long position, int y, int state, int phase, long brokenAt) {
    long due() { return brokenAt + TerrainRestoreQueue.DELAY; }
}
