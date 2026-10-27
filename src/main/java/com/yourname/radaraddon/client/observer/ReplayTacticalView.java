package com.yourname.radaraddon.client.observer;

import com.yourname.radaraddon.observer.ObserverView;

/**
 * Camera presets 1–7 of the replay's tactical view, relative to the selected vehicle (OBS-05; user 10-27 "那些视角按钮根本没有用": the
 * tactical camera used to sit at a fixed world bearing, so "tail" and "left wing" only changed the pitch and 2/5, 3/6 looked the same).
 * Each preset gives the flat direction from the vehicle to the camera, in the vehicle's own frame (forward F, left L = up x F), and a
 * pitch: 1 tail (behind), 2 / 3 left / right under the wing (rear quarter, low), 4 front, 5 / 6 left / right side, 7 top (from behind,
 * steep, so the vehicle's heading points up the screen). ORBIT (8) keeps its free world bearing; WEAPON (9) follows a munition. Pure.
 */
public final class ReplayTacticalView {
    private ReplayTacticalView() {
    }

    /**
     * Flat unit direction {dx, dz} from the vehicle to the camera for {@code view}, with the vehicle's forward (fx, fz) flattened
     * (a vertical vehicle uses +Z).
     */
    public static double[] direction(ObserverView view, double fx, double fz) {
        double n = Math.hypot(fx, fz);
        if (!(n > 1.0e-6)) {
            fx = 0;
            fz = 1;
        } else {
            fx /= n;
            fz /= n;
        }
        double lx = fz, lz = -fx;   // left = up x forward
        double dx, dz;
        switch (view) {
            case FRONT -> { dx = fx; dz = fz; }
            case WING_LEFT -> { dx = -fx * 0.6 + lx; dz = -fz * 0.6 + lz; }
            case WING_RIGHT -> { dx = -fx * 0.6 - lx; dz = -fz * 0.6 - lz; }
            case SIDE_LEFT -> { dx = lx; dz = lz; }
            case SIDE_RIGHT -> { dx = -lx; dz = -lz; }
            default -> { dx = -fx; dz = -fz; }   // CHASE, TOP, and anything else: behind
        }
        double m = Math.hypot(dx, dz);
        return new double[]{dx / m, dz / m};
    }

    /** Camera pitch above the vehicle (degrees) for the preset. */
    public static double pitch(ObserverView view) {
        return switch (view) {
            case TOP -> 80;
            case WING_LEFT, WING_RIGHT -> 6;
            case FRONT -> 12;
            case SIDE_LEFT, SIDE_RIGHT -> 15;
            default -> 18;
        };
    }

    /** The heading angle of the replay's tactical camera formula (camera = (sin h, ., -cos h) x horizontal) for a flat direction. */
    public static double heading(double[] direction) {
        return Math.atan2(direction[0], -direction[1]);
    }
}
