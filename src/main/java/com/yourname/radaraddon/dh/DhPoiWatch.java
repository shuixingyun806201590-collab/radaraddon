package com.yourname.radaraddon.dh;

import net.minecraft.server.level.ServerPlayer;

/** Radius is client intent; position and world are always obtained from the server. */
final class DhPoiWatch {
    final ServerPlayer player;
    final DhPoiWorld world;
    final DhRoadCursor roads = new DhRoadCursor();
    boolean roadsOnly;
    int radius;
    long expires, positionAt = Long.MIN_VALUE;
    double x, z;
    DhPoiWatch(ServerPlayer player, DhPoiWorld world, int radius, long tick) {
        this.player = player; this.world = world; renew(radius, tick);
    }
    void renew(int radius, long tick) { this.radius = radius; expires = tick + 120; }
    boolean contains(double x, double z, double extent) {
        return Math.hypot(this.x - x, this.z - z) + extent <= radius;
    }
}
