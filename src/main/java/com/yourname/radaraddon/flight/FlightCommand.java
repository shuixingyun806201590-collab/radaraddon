package com.yourname.radaraddon.flight;

/** Inputs are requests: profile/air authority limit actual aerodynamic force and moment. */
public final class FlightCommand {
    public final FlightGuidance guidance = new FlightGuidance();
    public boolean ignitionRequested = true;
    /** [0,1]; engine stage duration uses elapsed time, with unused fuel retained as mass. */
    public double throttle = 1;
    public double bodyForceX, bodyForceY, bodyForceZ;
    public double bodyTorqueX, bodyTorqueY, bodyTorqueZ;

    public boolean isFinite() {
        return Double.isFinite(throttle) && Double.isFinite(bodyForceX) && Double.isFinite(bodyForceY)
                && Double.isFinite(bodyForceZ) && Double.isFinite(bodyTorqueX)
                && Double.isFinite(bodyTorqueY) && Double.isFinite(bodyTorqueZ) && guidance.isFinite();
    }

    public void copyFrom(FlightCommand c) {
        ignitionRequested=c.ignitionRequested; throttle=c.throttle;
        bodyForceX=c.bodyForceX; bodyForceY=c.bodyForceY; bodyForceZ=c.bodyForceZ;
        bodyTorqueX=c.bodyTorqueX; bodyTorqueY=c.bodyTorqueY; bodyTorqueZ=c.bodyTorqueZ;
        guidance.copyFrom(c.guidance);
    }
}
