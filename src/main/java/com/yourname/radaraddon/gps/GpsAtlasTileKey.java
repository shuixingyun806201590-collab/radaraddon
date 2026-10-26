package com.yourname.radaraddon.gps;
public record GpsAtlasTileKey(String dimension,int lod,int rx,int rz){
    public static GpsAtlasTileKey at(String dim,int lod,int wx,int wz){int span=256<<lod;return new GpsAtlasTileKey(dim,lod,Math.floorDiv(wx,span),Math.floorDiv(wz,span));}
}
