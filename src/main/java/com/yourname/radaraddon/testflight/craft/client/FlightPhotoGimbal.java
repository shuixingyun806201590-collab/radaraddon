package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.client.eo.CannonSoftTrack;

import com.yourname.radaraddon.client.eo.EoCameraMath;
import com.yourname.radaraddon.testflight.craft.CraftAim;

/** Detached mouse intent lives in world angles; it must never be written to the flight input. */
final class FlightPhotoGimbal {
    private static final double MOUSE_SECONDS = .09, FOLLOW_SECONDS = .060, ROLL_SECONDS = .16;
    private static final double REFRAME_SECONDS = .15;
    private static final double BREAK_DEGREES = 2.5;
    private static final long STROKE_NANOS = 150_000_000L;
    private final CraftAim goal = new CraftAim(), cursor = new CraftAim();
    private double roll, strokeX, strokeY, manualRate;
    private long lastStroke;
    private boolean following, softFollowing, reframing;

    void begin(CraftAim view) {
        goal.set(view.yaw(), view.pitch());
        cursor.set(view.yaw(), view.pitch());
        following = softFollowing = reframing = false;
        lastStroke = 0;
        strokeX = strokeY = manualRate = 0;
    }

    void reset(CraftAim view) {
        begin(view);
        roll = 0;
    }

    boolean slewing(long now) {
        return !following && lastStroke != 0 && now - lastStroke < STROKE_NANOS;
    }

    double inputYaw() { return cursor.yaw(); }
    double inputPitch() { return cursor.pitch(); }

    /** Set the neutral composition only on station changes. Never pull against a manual stroke. */
    void reframe(double yaw, double pitch, long now) {
        if (slewing(now)) return;
        following = false;
        goal.set(yaw, pitch);
        cursor.set(yaw, pitch);
        reframing = true;
    }

    /** Only a deliberate stroke breaks a confirmed track. Keep every subpixel of free movement. */
    boolean mouse(double dx, double dy, double zoom, double rollDegrees, long now) {
        if (!Double.isFinite(dx) || !Double.isFinite(dy) || (dx == 0 && dy == 0)) return false;
        if (now - lastStroke >= STROKE_NANOS) {
            strokeX = strokeY = 0;
            cursor.set(goal.yaw(), goal.pitch());
        }
        reframing = false;
        manualRate = EoCameraMath.opticalRate(90, zoom);
        lastStroke = now;
        // Input y points down. Undo the picture's bank, then divide by optical magnification.
        double r = Math.toRadians(rollDegrees);
        double c = Math.cos(r) / zoom, s = Math.sin(r) / zoom;
        var input = EoCameraMath.slewScreen(cursor.yaw(), cursor.pitch(), dx*c - dy*s, dy*c + dx*s);
        cursor.set(input.yaw(), input.pitch());
        boolean release = following;
        if (following) {
            strokeX += dx;
            strokeY += dy;
            if (Math.hypot(strokeX, strokeY) < BREAK_DEGREES) return false;
            dx = strokeX;
            dy = strokeY;
            following = false;
            var moved = EoCameraMath.slewScreen(goal.yaw(), goal.pitch(), dx*c - dy*s, dy*c + dx*s);
            cursor.set(moved.yaw(), moved.pitch());
        }
        goal.set(cursor.yaw(), cursor.pitch());
        return release;
    }

    /** Ground compensation is independent of the mouse and does not impose the track-break threshold. */
    void stabilize(CraftAim view, double yaw, double pitch) {
        view.set(yaw, pitch);
        begin(view);
    }

    /** Cancel only the parallax of the moving eye. Target motion and manual bias keep their own damping. */
    void compensateSlide(CraftAim view, boolean soft, double oldX, double oldY, double oldZ,
                         double yaw, double pitch) {
        if (!(soft ? softFollowing : following)) return;
        double horizontal = Math.hypot(oldX, oldZ);
        if (horizontal <= 1e-6 || !Double.isFinite(horizontal + oldY)) return;
        double oldYaw = Math.toDegrees(Math.atan2(-oldX, oldZ));
        double oldPitch = Math.toDegrees(Math.atan2(-oldY, horizontal));
        view.move(Math.IEEEremainder(yaw - oldYaw, 360), pitch - oldPitch);
    }

    void soft(CraftAim view, double dt, double yaw, double pitch) {
        CannonSoftTrack.offset(view.yaw() - yaw, view.pitch() - pitch, dt);
        double target = Math.max(-89, Math.min(89, pitch + CannonSoftTrack.pitch()));
        double k = -Math.expm1(-Math.max(0, dt) / .075);
        view.move(Math.IEEEremainder(yaw + CannonSoftTrack.yaw() - view.yaw(), 360) * k,
                (target - view.pitch()) * k);
        // Keep the flight cursor and the free camera demand at the last manual input.
        following = reframing = false;
        softFollowing = true;
        lastStroke = 0;
        manualRate = strokeX = strokeY = 0;
    }

    void update(CraftAim view, double dt, boolean tracking, double yaw, double pitch) {
        softFollowing = false;
        if (tracking) {
            reframing = false;
            if (!following) {
                strokeX = strokeY = 0;
                lastStroke = 0;
            }
            goal.set(yaw, pitch);
        } else if (following) {
            // If the server lost the target, hold the displayed direction, not the last demand.
            goal.set(view.yaw(), view.pitch());
            cursor.set(view.yaw(), view.pitch());
        }
        following = tracking;
        double seconds = tracking ? FOLLOW_SECONDS : reframing ? REFRAME_SECONDS : MOUSE_SECONDS;
        double amount = EoCameraMath.approach(0, 1, dt, seconds);
        double dx = Math.IEEEremainder(goal.yaw() - view.yaw(), 360);
        double dy = goal.pitch() - view.pitch();
        if (!tracking && !reframing && manualRate > 0) {
            double distance = Math.hypot(dx, dy);
            if (distance > manualRate * .1) {
                // Keep at most 100ms of pending motion. Letting STB recapture while still slewing would jump.
                double fraction = manualRate * .1 / distance;
                dx *= fraction;
                dy *= fraction;
                goal.set(view.yaw()+dx, view.pitch()+dy);
                cursor.set(goal.yaw(), goal.pitch());
            }
            amount = Math.min(amount, manualRate * dt / Math.max(1e-8, Math.hypot(dx, dy)));
        }
        view.move(dx * amount, dy * amount);
        if (tracking) {
            goal.set(view.yaw(), view.pitch());
            if (lastStroke == 0 || System.nanoTime() - lastStroke >= STROKE_NANOS)
                cursor.set(view.yaw(), view.pitch());
        }
    }

    /** Right wing down is positive in Forge. Using its vertical component avoids the ±180° seam. */
    float bank(double rightY, double blend, double dt) {
        double bank = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, -rightY))));
        double target = Math.max(-6, Math.min(6, bank * .12));
        roll = blend > 0 ? EoCameraMath.approach(roll, target, dt, ROLL_SECONDS) : 0;
        return (float) (roll * blend);
    }
}
