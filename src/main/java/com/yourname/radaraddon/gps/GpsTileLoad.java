package com.yourname.radaraddon.gps;
import java.nio.file.Path;
/** Immutable worker result; null data with empty error means a cache miss, never a corrupt file. */
public record GpsTileLoad(Path dir,long epoch,int lod,int rx,int rz,GpsTileData data,String error) {}
