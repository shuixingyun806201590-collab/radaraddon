package com.yourname.radaraddon.observer.record;

import com.yourname.radaraddon.observer.ObserverFeedShip;

/**
 * A hull's entry in a server segment's body table (OBS-07), as the client codec stores it: name, shipyard size, roster facing, and the
 * anchor every pose of this segment refers to. Visual appearance may arrive over several bounded sampling ticks.
 */
public record ReplayRecordBody(long id, String name, double sizeX, double sizeY, double sizeZ, int facing,
                               double anchorX, double anchorY, double anchorZ, double offsetX, double offsetY, double offsetZ,
                               ReplayRecordAppearance appearance,long airframeId) {
    static ReplayRecordBody of(ReplayRecordHull h) {
        ObserverFeedShip f = h.pose();
        double sx = f.maxX() - f.minX(), sy = f.maxY() - f.minY(), sz = f.maxZ() - f.minZ();
        double m = ReplayRecordLimits.MAX_SIZE;
        if (!(sx > 0 && sx <= m && sy > 0 && sy <= m && sz > 0 && sz <= m)) return null;
        double ax = (f.minX() + f.maxX()) * .5, ay = (f.minY() + f.maxY()) * .5, az = (f.minZ() + f.maxZ()) * .5;
        String name = clean(h.name(), h.id());
        int facing = h.facing() >= 0 && h.facing() < 6 ? h.facing() : 3;
        return new ReplayRecordBody(h.id(), name, sx, sy, sz, facing, ax, ay, az,
                Math.floor(f.minX()) - ax, Math.floor(f.minY()) - ay, Math.floor(f.minZ()) - az, null,f.airframeId());
    }

    ReplayRecordBody withAppearance(ReplayRecordAppearance a) {
        if (a == null || a == appearance) return this;
        if (Math.abs(a.minX() - anchorX) > 4096 || Math.abs(a.minY() - anchorY) > 4096 || Math.abs(a.minZ() - anchorZ) > 4096) return this;
        return new ReplayRecordBody(id, name, a.sizeX(), a.sizeY(), a.sizeZ(), facing, anchorX, anchorY, anchorZ,
                a.minX() - anchorX, a.minY() - anchorY, a.minZ() - anchorZ, a,airframeId);
    }

    int blocks() { return appearance == null ? 0 : appearance.cells().size(); }
    String note() { return appearance == null ? ReplayRecordLimits.BODY_NOTE : appearance.note(); }
    long visualCost() { return ReplayRecordSegment.text(note()) + (appearance == null ? 0 : appearance.cost()); }

    /** Control characters and formatting codes removed, at most 64 chars (the roster's rule); empty becomes "载具 #id". */
    static String clean(String name, long id) {
        String n = name == null ? "" : name.replaceAll("[\\p{Cntrl}§]", "").strip();
        if (n.length() > 64) n = n.substring(0, 64);
        return n.isEmpty() ? "载具 #" + id : n;
    }
}
