package com.yourname.radaraddon.campaign.client;

/** Projection is read after the camera, lens animation and all FOV modifiers have run. */
public final class GroundLod {
    private GroundLod() {}

    public static double ratio(double projectionY, double baseDegrees) {
        double gain = Math.abs(projectionY) * Math.tan(Math.toRadians(baseDegrees) * .5);
        return Double.isFinite(gain) && gain > .001 ? 1 / gain : 1;
    }

    public static int choose(double distance, int previous) {
        if (previous < 0 || previous > 3)
            return distance < 32 ? 0 : distance < 96 ? 1 : distance < 260 ? 2 : 3;
        // A zoom jump may cross several bands in a single frame.
        if (previous == 3 && distance < 234) previous = 2;
        if (previous == 2 && distance < 86.4) previous = 1;
        if (previous == 1 && distance < 28.8) previous = 0;
        if (previous == 0 && distance > 35.2) previous = 1;
        if (previous == 1 && distance > 105.6) previous = 2;
        if (previous == 2 && distance > 286) previous = 3;
        return previous;
    }
}
