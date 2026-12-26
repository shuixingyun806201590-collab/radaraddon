package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.client.eo.EoCameraMath;
import com.yourname.radaraddon.testflight.craft.CraftAim;

/** Detached mouse intent lives in world angles; it must never be written to the flight input. */
final class FlightPhotoGimbal {
    private static final double MOUSE_SECONDS = .045, FOLLOW_SECONDS = .060, ROLL_SECONDS = .16;
    private static final double BREAK_DEGREES = 2.5;
    private static final long STROKE_NANOS = 150_000_000L;
    private final CraftAim goal = new CraftAim();
    private double roll, strokeX, strokeY;
    private long lastStroke;
    private boolean following;

    void begin(CraftAim view) {
        goal.set(view.yaw(), view.pitch());
        following = false;
        lastStroke = 0;
        strokeX = strokeY = 0;
    }

    void reset(CraftAim view) {
        begin(view);
        roll = 0;
    }

    boolean slewing(long now) {
        return !following && lastStroke != 0 && now - lastStroke < STROKE_NANOS;
    }

    /** Clearance below the belly, in local blocks. Minecraft pitch is positive downwards. */
    static double clearance(double pitch) {
        double t = Math.max(0, Math.min(1, pitch / 30.0));
        return .25 + .95 * t * t * (3 - 2*t);
    }

    /** Only a deliberate stroke breaks a confirmed track. Keep every subpixel of free movement. */
    boolean mouse(double dx, double dy, double zoom, double rollDegrees, long now) {
        if (!Double.isFinite(dx) || !Double.isFinite(dy) || (dx == 0 && dy == 0)) return false;
        if (now - lastStroke >= STROKE_NANOS) strokeX = strokeY = 0;
        lastStroke = now;
        boolean release = following;
        if (following) {
            strokeX += dx;
            strokeY += dy;
            if (Math.hypot(strokeX, strokeY) < BREAK_DEGREES) return false;
            dx = strokeX;
            dy = strokeY;
            following = false;
        }
        // Input y points down. Undo the picture's bank, then divide by optical magnification.
        double r = Math.toRadians(rollDegrees);
        double c = Math.cos(r) / zoom, s = Math.sin(r) / zoom;
        var moved = EoCameraMath.slewScreen(goal.yaw(), goal.pitch(), dx*c - dy*s, dy*c + dx*s);
        goal.set(moved.yaw(), moved.pitch());
        return release;
    }

    void update(CraftAim view, double dt, boolean tracking, double yaw, double pitch) {
        if (tracking) {
            if (!following) {
                strokeX = strokeY = 0;
                lastStroke = 0;
            }
            goal.set(yaw, pitch);
        } else if (following) {
            // If the server lost the target, hold the displayed direction, not the last demand.
            goal.set(view.yaw(), view.pitch());
        }
        following = tracking;
        double amount = EoCameraMath.approach(0, 1, dt, tracking ? FOLLOW_SECONDS : MOUSE_SECONDS);
        view.move(Math.IEEEremainder(goal.yaw() - view.yaw(), 360) * amount,
                (goal.pitch() - view.pitch()) * amount);
        if (tracking) goal.set(view.yaw(), view.pitch());
    }

    /** Right wing down is positive in Forge. Using its vertical component avoids the ±180° seam. */
    float bank(double rightY, double blend, double dt) {
        double bank = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, -rightY))));
        double target = Math.max(-6, Math.min(6, bank * .12));
        roll = blend > 0 ? EoCameraMath.approach(roll, target, dt, ROLL_SECONDS) : 0;
        return (float) (roll * blend);
    }
}
