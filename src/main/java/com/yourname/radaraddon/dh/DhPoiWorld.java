package com.yourname.radaraddon.dh;

import net.minecraft.server.level.ServerLevel;

/** One real world identity; no renderer, custom terrain store or full-world scanner. */
final class DhPoiWorld {
    final ServerLevel level;
    final DhPoiUpdates updates = new DhPoiUpdates();
    DhPoiWorld(ServerLevel level) { this.level = level; }
}
