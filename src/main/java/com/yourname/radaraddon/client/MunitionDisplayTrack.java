package com.yourname.radaraddon.client;

import com.yourname.radaraddon.munition.runtime.net.MunitionSnapshot;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;

/** Client presentation history; never runs guidance, collision or damage. */
final class MunitionDisplayTrack {
    private MunitionSnapshot older;
    private long olderTick;
    MunitionSnapshot previous, current;
    long previousTick, currentTick, receivedTick;
    long lastFxTick = Long.MIN_VALUE;
    Entity actual, proxy;
    double x, y, z;
    final Quaternionf rotation = new Quaternionf();
    final Quaternionf nextRotation = new Quaternionf();

    void update(MunitionSnapshot state, long serverTick, long clientTick) {
        if (current == null || state.generation() != current.generation()) {
            older = null;
            previous = state;
            previousTick = serverTick;
        } else {
            older = previous;
            olderTick = previousTick;
            previous = current;
            previousTick = currentTick;
        }
        current = state;
        currentTick = serverTick;
        receivedTick = clientTick;
    }

    /**
     * Interpolation delay in ticks: one snapshot interval plus a tick (at least 2). Far rounds are sent every 2 or
     * 10 ticks (MunitionSyncPolicy); a fixed 2-tick delay ran past the newest snapshot, extrapolated, then snapped
     * back when the next one landed (user 10-21: bombs twitching).
     */
    double delay() {
        long spacing = currentTick - previousTick;
        return spacing <= 0 ? 2.0 : Math.max(2.0, Math.min(12.0, spacing + 1.0));
    }

    void sample(double tick) {
        MunitionSnapshot a = previous, b = current;
        long from = previousTick, to = currentTick;
        // One extra interval covers the interpolation delay immediately after a packet arrives.
        if (tick < from && older != null && olderTick < from) {
            b = a;
            a = older;
            to = from;
            from = olderTick;
        }
        if (tick <= to && to > from) {
            double alpha = Math.max(0, Math.min(1, (tick - from) / (to - from)));
            x = a.x() + (b.x() - a.x()) * alpha;
            y = a.y() + (b.y() - a.y()) * alpha;
            z = a.z() + (b.z() - a.z()) * alpha;
            rotation.set(a.qx(), a.qy(), a.qz(), a.qw()).normalize();
            nextRotation.set(b.qx(), b.qy(), b.qz(), b.qw()).normalize();
            rotation.slerp(nextRotation, (float)alpha).normalize();
        } else {
            // Never fabricate prolonged flight after a dropped/late lifecycle update.
            double seconds = Math.max(0, Math.min(2.0, tick - currentTick)) / 20.0;
            x = b.x() + b.vx() * seconds;
            y = b.y() + b.vy() * seconds;
            z = b.z() + b.vz() * seconds;
            rotation.set(b.qx(), b.qy(), b.qz(), b.qw()).normalize();
        }
    }
}
