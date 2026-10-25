package com.yourname.radaraddon.observer;

/** World-space camera and aim point. Roll is in degrees; no game/render objects are retained. */
public record ObserverPose(double x, double y, double z,
                           double lookX, double lookY, double lookZ, double rollDegrees) {
}
