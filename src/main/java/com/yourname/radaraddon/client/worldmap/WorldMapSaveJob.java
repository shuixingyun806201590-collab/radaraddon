package com.yourname.radaraddon.client.worldmap;
import com.yourname.radaraddon.gps.GpsTileData;
import java.nio.file.Path;
/** Client-thread snapshot handed to the bounded disk queue. */
record WorldMapSaveJob(Path file,GpsTileData data) {}
