package com.yourname.radaraddon.observer.record;

import com.yourname.radaraddon.observer.ObserverFeedShip;

/**
 * One hull in a server recording frame (OBS-07): the replay feed's pose (ObserverFeedShip: shipyard bounds, world centre, local axes),
 * whether a player rides or drives it, its distance to the nearest crewed hull, and the roster name and facing (only read when the
 * segment first sees the hull). Top-level record.
 */
public record ReplayRecordHull(ObserverFeedShip pose, boolean crewed, double crewDistance, String name, int facing,
                               ReplayRecordAppearance appearance) {
    public ReplayRecordHull(ObserverFeedShip pose, boolean crewed, double crewDistance, String name, int facing) {
        this(pose, crewed, crewDistance, name, facing, null);
    }
    public long id() {
        return pose.shipId();
    }
}
