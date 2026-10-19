package com.yourname.radaraddon.ai.acm;

/** One tick's launch intent. Server thread only; never retained across a level tick. */
final class AcmLaunchRequest {
    final long tick;
    final Runnable commit;
    AcmLaunchRequest(long tick, Runnable commit) { this.tick = tick; this.commit = commit; }
}
