package com.yourname.radaraddon.flight;

/** World-space observation only. No speed request and no reference to an entity or world. */
public final class FlightGuidance {
    public boolean active, directionOnly;
    public double x, y, z, expiresAtSeconds;
    /** Angle from current velocity (body forward at rest), in radians. */
    public double fieldOfViewRad = Math.PI;
    public void clear() { active = false; directionOnly = false; x = y = z = expiresAtSeconds = 0; fieldOfViewRad = Math.PI; }
    public void set(double x, double y, double z, boolean directionOnly, double fov, double expires) {
        this.x=x; this.y=y; this.z=z; this.directionOnly=directionOnly;
        fieldOfViewRad=fov; expiresAtSeconds=expires; active=true;
    }
    public void copyFrom(FlightGuidance s) {
        active=s.active; directionOnly=s.directionOnly; x=s.x; y=s.y; z=s.z;
        fieldOfViewRad=s.fieldOfViewRad; expiresAtSeconds=s.expiresAtSeconds;
    }
    public boolean equals(Object other) {
        if (!(other instanceof FlightGuidance g)) return false;
        return active == g.active && directionOnly == g.directionOnly && x == g.x && y == g.y && z == g.z
                && expiresAtSeconds == g.expiresAtSeconds && fieldOfViewRad == g.fieldOfViewRad;
    }
    public int hashCode() {
        return java.util.Objects.hash(active, directionOnly, x, y, z, expiresAtSeconds, fieldOfViewRad);
    }
    public boolean isFinite() {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
            && Double.isFinite(expiresAtSeconds) && expiresAtSeconds>=0
            && Double.isFinite(fieldOfViewRad) && fieldOfViewRad>=0 && fieldOfViewRad<=Math.PI;
    }
}
