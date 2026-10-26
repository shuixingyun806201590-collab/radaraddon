package com.yourname.radaraddon.client.worldmap;

/** Final-field DH data points are handed off; texture/biome painting remains on the client thread. */
public record WorldMapDhResult(long epoch,Object wrapper,int x,int z,Object[] points,String error) {
    public WorldMapDhResult {points=points==null?new Object[0]:points.clone();}
}
