package com.yourname.radaraddon.client.worldmap;
import java.nio.file.Path;
/** Detached tile waiting for space in the bounded disk writer. */
record WorldMapRetiredTile(Path directory,WorldMapTile tile) {}
