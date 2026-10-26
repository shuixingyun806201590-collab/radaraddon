package com.yourname.radaraddon.client.worldmap;
import com.yourname.radaraddon.gps.GpsTileData;
import java.nio.file.Path;
/** null data + empty error is a miss; malformed cache remains a visible error and is never overwritten. */
record WorldMapLoadResult(Path dir,long epoch,int lod,int rx,int rz,GpsTileData data,String error) {}
