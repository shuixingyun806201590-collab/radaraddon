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

    // Cover two undelivered sends and one tick of phase error before freezing a moving model.
    private double horizon() { return Math.min(12, 1 + 2*Math.max(2, currentTick - previousTick)); }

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
            double seconds = stopped ? 0 : Math.max(0, Math.min(horizon(), tick - predictionStart)) / 20.0;
            x = b.x() + b.vx() * seconds;
            y = b.y() + b.vy() * seconds;
            z = b.z() + b.vz() * seconds;
            rotation.set(b.qx(), b.qy(), b.qz(), b.qw()).normalize();
        }
    }
}
