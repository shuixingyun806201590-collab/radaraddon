package com.yourname.radaraddon.client.worldmap;
/** Coalesced dirty rectangle; no recursive whole-map fold. */
final class WorldMapFoldJob {
    final long key;int x0,z0,x1,z1;
    WorldMapFoldJob(long key,int x,int z,int w,int h){this.key=key;x0=x&~1;z0=z&~1;x1=Math.min(256,(x+w+1)&~1);z1=Math.min(256,(z+h+1)&~1);}
    void merge(WorldMapFoldJob b){x0=Math.min(x0,b.x0);z0=Math.min(z0,b.z0);x1=Math.max(x1,b.x1);z1=Math.max(z1,b.z1);}
}
