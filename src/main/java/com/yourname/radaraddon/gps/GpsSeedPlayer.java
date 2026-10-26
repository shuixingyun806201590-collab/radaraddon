package com.yourname.radaraddon.gps;
final class GpsSeedPlayer {
    long session,lastTick;int credits=4;
    GpsSeedPlayer(long session,long tick){this.session=session;lastTick=tick;}
    boolean take(long tick){long elapsed=Math.max(0,tick-lastTick);if(elapsed>=5){credits=(int)Math.min(4,credits+elapsed/5);lastTick=tick;}if(credits==0)return false;credits--;return true;}
}
