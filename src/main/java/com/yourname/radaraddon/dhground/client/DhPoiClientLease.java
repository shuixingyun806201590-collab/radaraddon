package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhPoiDemandPacket;

/** Client-thread lease state; no terrain data, chunk scanning, worker or renderer. */
final class DhPoiClientLease {
    static final int HEARTBEAT_TICKS = 40;
    private Object connection, world;
    private boolean advertised, roadsOnly;
    private int radius, heartbeat;

    DhPoiDemandPacket tick(Object currentConnection, Object currentWorld, boolean canSend,
            boolean requested, int requestedRadius) {
        return tick(currentConnection,currentWorld,canSend,requested,requestedRadius,false);
    }

    DhPoiDemandPacket tick(Object currentConnection, Object currentWorld, boolean canSend,
            boolean requested, int requestedRadius, boolean onlyRoads) {
        if (connection != currentConnection) {
            clear();
            connection = currentConnection;
        }
        boolean changedWorld = world != currentWorld;
        world = currentWorld;
        if (connection == null || !canSend) {
            advertised = false;
            heartbeat = 0;
            return null;
        }
        boolean enabled = requested && world != null
                && requestedRadius >= DhPoiDemandPacket.MIN_RADIUS && requestedRadius <= DhPoiDemandPacket.MAX_RADIUS;
        if (!enabled) {
            if (!advertised) return null;
            advertised = false;
            heartbeat = 0;
            return new DhPoiDemandPacket(false, radius);
        }
        if (advertised && roadsOnly == onlyRoads && !changedWorld && requestedRadius == radius && --heartbeat > 0) return null;
        advertised = true;
        roadsOnly = onlyRoads;
        radius = requestedRadius;
        heartbeat = HEARTBEAT_TICKS;
        return new DhPoiDemandPacket(true, radius, roadsOnly);
    }

    boolean advertised() { return advertised; }

    void clear() {
        connection = world = null;
        advertised = false;
        radius = heartbeat = 0;
    }
}
