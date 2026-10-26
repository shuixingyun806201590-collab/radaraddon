package com.yourname.radaraddon.gps;
import java.nio.file.Path;
record GpsTileRead(Path dir,Path file,long epoch,int lod,int rx,int rz) {}
