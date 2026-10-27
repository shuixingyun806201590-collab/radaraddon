package com.yourname.radaraddon.client.observer.replay;

import java.nio.file.attribute.FileTime;

record ReplayMapCachedTile(FileTime modified, long bytes, ReplayGpsTile tile) {}
