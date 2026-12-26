package com.yourname.radaraddon.client.director;

/** Captured at source speed. The edit stage alone applies timeline retiming and fades. */
record DirectorShot(String camId, int startTick, int endTick, DirectorLens lens) {}
