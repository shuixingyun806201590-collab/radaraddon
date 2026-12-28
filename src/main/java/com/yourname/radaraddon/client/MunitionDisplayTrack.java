package com.yourname.radaraddon.client;

import com.yourname.radaraddon.munition.runtime.net.MunitionSnapshot;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;

/** Client presentation history; never runs guidance, collision or damage. */
final class MunitionDisplayTrack {
    private final FlightSnapshotHistory<MunitionSnapshot> history = new FlightSnapshotHistory<>();
    private final FlightPlayout playout = new FlightPlayout(2, 12);
    MunitionSnapshot previous, current;
    long previousTick, currentTick, receivedTick;
    long lastFxTick = Long.MIN_VALUE;
    Entity actual, proxy;
    double x, y, z;
    double shownX, shownY, shownZ;
    long poseFrame = Long.MIN_VALUE;
    long submittedPass = Long.MIN_VALUE;
    float shownYaw, shownPitch;
    final Quaternionf shownRotation = new Quaternionf();
    private double shownAt = Double.NaN;
    private double rawX, rawY, rawZ, targetX, targetY, targetZ;
    private double offsetX, offsetY, offsetZ;
    private double predictionStart;
    private long firstTick;
    final Quaternionf rotation = new Quaternionf();
    final Quaternionf nextRotation = new Quaternionf();

    void update(MunitionSnapshot state, long serverTick, long clientTick, double clock, long receiptNanos, double rate) {
        if (current != null && discontinuous(state, serverTick)) {
            history.reset();
            playout.reset();
            current = null;
            predictionStart = serverTick;
            shownAt = Double.NaN;
            poseFrame = Long.MIN_VALUE;
            offsetX = offsetY = offsetZ = 0;
        }
        playout.observe(serverTick, receiptNanos, rate);
        history.add(serverTick, state);
        if (current == null) {
            previous = state;
            previousTick = serverTick;
            firstTick = serverTick;
        } else {
            previous = current;
            previousTick = currentTick;
        }
        current = state;
        currentTick = serverTick;
        receivedTick = clientTick;
        double arrival = clock - playout.delay();
        predictionStart = arrival > serverTick + horizon() ? arrival : serverTick;

        if (Double.isFinite(shownAt) && (shownAt > previousTick || shownAt < history.tick(history.floor(shownAt)))) {
            // At the exact last displayed time, replace the old prediction (or evicted history).
            // Keep its onscreen origin, then retire only this discrepancy with later movement.
            sample(shownAt);
            double dx = x - rawX, dy = y - rawY, dz = z - rawZ;
            offsetX -= dx; offsetY -= dy; offsetZ -= dz;
            targetX += dx; targetY += dy; targetZ += dz;
            rawX = x; rawY = y; rawZ = z;
        }
    }

    // Long flights can cover hundreds of blocks between samples. Test the motion envelope,
    // not a fixed packet distance. A berth transfer must never interpolate through the world.
    private boolean discontinuous(MunitionSnapshot next, long stamp) {
        double dt = Math.max(1L, stamp - currentTick) / 20.0;
        double dx = next.x()-current.x(), dy = next.y()-current.y(), dz = next.z()-current.z();
        double limit = 128 + 1.5 * dt * Math.max(speed(current), speed(next));
        return dx*dx + dy*dy + dz*dz > limit*limit;
    }

    private static double speed(MunitionSnapshot s) {
        return Math.sqrt((double)s.vx()*s.vx() + (double)s.vy()*s.vy() + (double)s.vz()*s.vz());
    }

    // Only the render pass advances this state. poseWriter sampling must not consume a correction.
    void orient(double at) {
        if (!Double.isFinite(shownAt)) shownRotation.set(rotation);
        else if (at > shownAt)
            shownRotation.slerp(rotation, (float)-Math.expm1(-(at-shownAt)/.65)).normalize();
    }

    double presentationTime(double clock) {
        return playout.sample(clock);
    }

    // Client tick updates compatibility fields; only a rendered frame can advance the presentation cursor.
    double tickTime(double clock) { return clock - playout.delay(); }

    /** Take the sampled path directly. Only a real change of representation or prediction adds an offset. */
    void present(double at, double tx, double ty, double tz, net.minecraft.world.phys.Vec3 handoff) {
        if (handoff != null) {
            offsetX = handoff.x - tx; offsetY = handoff.y - ty; offsetZ = handoff.z - tz;
        } else if (Double.isFinite(shownAt)) {
            if (at <= shownAt) return;
            if (offsetX != 0 || offsetY != 0 || offsetZ != 0) {
                double dx = tx-targetX, dy = ty-targetY, dz = tz-targetZ;
                double travel = Math.sqrt(dx*dx + dy*dy + dz*dz);
                double error = Math.sqrt(offsetX*offsetX + offsetY*offsetY + offsetZ*offsetZ);
                // At most 35% of this actual path step pays down the handoff. A parked round stays parked.
                double budget = .35 * travel;
                double keep = error <= Math.min(1e-6, budget) ? 0
                        : 1 - Math.min(-Math.expm1(-(at-shownAt) / 2), budget / error);
                offsetX *= keep; offsetY *= keep; offsetZ *= keep;
            }
        }
        shownAt = at;
        rawX = x; rawY = y; rawZ = z;
        targetX = tx; targetY = ty; targetZ = tz;
        shownX = tx + offsetX; shownY = ty + offsetY; shownZ = tz + offsetZ;
    }

    // MunitionTypes kind 3 is close missile, kind 5 is the modular ordinance missile.
    private boolean missile() { return current.kind() == 3 || current.kind() == 5; }

    private double horizon() {
        if (missile()) return 8;
        // Bridge the first four-tick send plus one missed packet. Late arrivals stay bounded.
        if (currentTick == previousTick && predictionStart <= currentTick) return 9;
        return Math.min(12, 1 + 2*Math.max(2, currentTick - previousTick));
    }

    void sample(double tick) {
        int left = history.floor(tick);
        int right = left == history.newest() ? left : history.next(left);
        MunitionSnapshot a = history.get(left), b = history.get(right);
        long from = history.tick(left), to = history.tick(right);
        if (tick < from) {
            // Start on the rail when available and keep moving through the initial two-tick buffer.
            // Never extend this cold-start estimate backwards from history overwritten by a burst.
            boolean still = to > from && a.x()==b.x() && a.y()==b.y() && a.z()==b.z();
            double seconds = from == firstTick && !still ? Math.max(-2, tick-from) / 20 : 0;
            x = a.x() + seconds*a.vx(); y = a.y() + seconds*a.vy(); z = a.z() + seconds*a.vz();
            rotation.set(a.qx(), a.qy(), a.qz(), a.qw()).normalize();
        } else if (to > from) {
            double alpha = (tick - from) / (to - from);
            x = a.x() + (b.x() - a.x()) * alpha;
            y = a.y() + (b.y() - a.y()) * alpha;
            z = a.z() + (b.z() - a.z()) * alpha;
            rotation.set(a.qx(), a.qy(), a.qz(), a.qw()).normalize();
            nextRotation.set(b.qx(), b.qy(), b.qz(), b.qw()).normalize();
            rotation.slerp(nextRotation, (float)alpha).normalize();
        } else {
            // Never fabricate prolonged flight after a dropped/late lifecycle update.
            boolean stopped = previousTick < currentTick && previous.x()==current.x()
                    && previous.y()==current.y() && previous.z()==current.z();
            double elapsed = Math.max(0, tick - predictionStart);
            double seconds = stopped ? 0 : (missile() ? FlightPlayout.missileLead(elapsed) : Math.min(horizon(), elapsed)) / 20.0;
            x = b.x() + b.vx() * seconds;
            y = b.y() + b.vy() * seconds;
            z = b.z() + b.vz() * seconds;
            rotation.set(b.qx(), b.qy(), b.qz(), b.qw()).normalize();
        }
    }
}
