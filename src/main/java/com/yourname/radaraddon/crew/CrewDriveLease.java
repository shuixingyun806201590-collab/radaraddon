package com.yourname.radaraddon.crew;

import java.util.UUID;
import java.util.Set;

/** A temporary hand-over lasts only as long as the same rider stays aboard. */
final class CrewDriveLease {
    UUID temporary;
    int stopped;
    UUID choose(UUID driver, UUID commander, Set<UUID> aboard, UUID request) {
        if (driver != null) { temporary = null; return driver; }
        if (temporary != null && !aboard.contains(temporary)) temporary = null;
        if (request != null && aboard.contains(request)) {
            if (request.equals(commander)) temporary = null;
            else if (commander == null && temporary == null) temporary = request;
        }
        return temporary != null ? temporary : commander;
    }
    CrewDriveIntent input(CrewDriveIntent before, float forward, float left, boolean brake, double speed) {
        if (brake || forward >= 0 || !Double.isFinite(speed) || speed > 0.35) stopped = 0;
        else if (stopped < 5) stopped++;
        if (brake || forward < 0 && stopped < 5) return new CrewDriveIntent(0, 0, 1);
        return CrewDriveRules.next(before, forward, left, false, 0.05);
    }
}
