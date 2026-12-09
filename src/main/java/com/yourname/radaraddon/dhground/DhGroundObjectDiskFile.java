package com.yourname.radaraddon.dhground;

import java.nio.file.Path;

record DhGroundObjectDiskFile(Path path, long modified, long bytes) {}
