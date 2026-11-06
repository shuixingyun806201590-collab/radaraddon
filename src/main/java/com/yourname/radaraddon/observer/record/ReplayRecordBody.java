package com.yourname.radaraddon.observer.record;

import com.yourname.radaraddon.observer.ObserverFeedShip;

/**
 * A hull's entry in a server segment's body table (OBS-07), as the client codec stores it: name, shipyard size, roster facing, and the
 * anchor (bounds centre when first seen) every pose of this segment refers to; originOffset is floor(min) minus that anchor. No blocks:
 * the server never reads hull blocks for a recording (ReplayRecordLimits.BODY_NOTE). Top-level record.
 */
public record ReplayRecordBody(long id, String name, double sizeX, double sizeY, double sizeZ, int facing,
                               double anchorX, double anchorY, double anchorZ, double offsetX, double offsetY, double offsetZ) {
    static ReplayRecordBody of(ReplayRecordHull h) {
        ObserverFeedShip f = h.pose();
        double sx = f.maxX() - f.minX(), sy = f.maxY() - f.minY(), sz = f.maxZ() - f.minZ();
        double m = ReplayRecordLimits.MAX_SIZE;
        if (!(sx > 0 && sx <= m && sy > 0 && sy <= m && sz > 0 && sz <= m)) return null;
        double ax = (f.minX() + f.maxX()) * .5, ay = (f.minY() + f.maxY()) * .5, az = (f.minZ() + f.maxZ()) * .5;
        String name = clean(h.name(), h.id());
        int facing = h.facing() >= 0 && h.facing() < 6 ? h.facing() : 3;
        return new ReplayRecordBody(h.id(), name, sx, sy, sz, facing, ax, ay, az,
                Math.floor(f.minX()) - ax, Math.floor(f.minY()) - ay, Math.floor(f.minZ()) - az);
    }

    /** Control characters and formatting codes removed, at most 64 chars (the roster's rule); empty becomes "载具 #id". */
    static String clean(String name, long id) {
        String n = name == null ? "" : name.replaceAll("[\\p{Cntrl}§]", "").strip();
        if (n.length() > 64) n = n.substring(0, 64);
        return n.isEmpty() ? "载具 #" + id : n;
    }
}
