package com.yourname.radaraddon.gps;

/** UUID-scoped request bucket; nonce rotation cannot refill it. Half-token units refill 2 per tick. */
final class GpsAtlasPlayer{
    long lastTick;int credits=20,cx=Integer.MIN_VALUE,cz,scanIndex;
    GpsAtlasPlayer(long tick){lastTick=tick;}
    boolean take(long tick){if(tick>lastTick){credits=(int)Math.min(20,credits+Math.min(100,tick-lastTick)*2);lastTick=tick;}if(credits<5)return false;credits-=5;return true;}
}
