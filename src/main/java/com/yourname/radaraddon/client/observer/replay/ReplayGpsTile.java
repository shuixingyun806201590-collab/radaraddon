package com.yourname.radaraddon.client.observer.replay;

/** CPU-only decoded GPS cache tile; never constructs a live-world texture or touches the map sampler. */
record ReplayGpsTile(int[] colors, short[] heights, byte[] quality) {}
