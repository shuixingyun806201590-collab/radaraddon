package com.yourname.radaraddon.client;

import com.yourname.radaraddon.weaponecho.WeaponEchoRow;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/** Sample authoritative server ticks; packet arrival only adjusts the playback delay. */
final class WeaponEchoTrack {
    private final FlightSnapshotHistory<WeaponEchoRow> history = new FlightSnapshotHistory<>();
    private final FlightPlayout playout = new FlightPlayout(2, 12);
    boolean farPass, fallWhistle, missile;
    WeaponEchoRow current;
    long currentTick, received;
    Entity proxy;
    double x, y, z, lastDrawX, lastDrawY, lastDrawZ;
    long lastDrawTime;
    float yaw, pitch;
    private double offsetX, offsetY, offsetZ;
    private double correctionStart, correctionTicks, span = 2, leadLimit = 12;
    private boolean stationary;
    boolean stationary() { return stationary; }
    private double predictionStart;
    private float yawOffset, pitchOffset;

    /** Travel between the last frame drawn by one renderer and the first frame drawn by the other. */
    static double handoffTicks(long elapsedNanos, double tickRate) {
        return Math.min(2, Math.max(0, elapsedNanos * 2e-8 * tickRate));
    }

    void update(WeaponEchoRow row, long tick, long local, double time, long receiptNanos, double rate) {
        boolean same = current != null && current.typeId() == row.typeId();
        if (same && tick <= currentTick) return;
        if (same) sample(time);
        else {
            history.reset();
            playout.reset();
            proxy = null;
        }
        float oldYaw = yaw, oldPitch = pitch;
        double fromX = same ? x : row.x(), fromY = same ? y : row.y(), fromZ = same ? z : row.z();
        span = same ? Math.max(1, Math.min(10, tick-currentTick)) : 2;
        stationary = same && row.x()==current.x() && row.y()==current.y() && row.z()==current.z();
        current = row;
        currentTick = tick;
        received = local;
        history.add(tick, row);
        playout.observe(tick, receiptNanos, rate);
        // An accepted delayed snapshot must not arrive with its entire lead already spent.
        double arrival = playout.sample(time);
        predictionStart = arrival > tick + 8 ? arrival : tick;
        leadLimit = 12 + Math.max(0, Math.min(6, arrival-tick));
        yawOffset = pitchOffset = 0;
        handoff(fromX, fromY, fromZ, time);
        if (same) {
            yawOffset = Mth.rotLerp(1, yaw, oldYaw) - yaw;
            pitchOffset = Mth.rotLerp(1, pitch, oldPitch) - pitch;
            yaw += yawOffset;
            pitch += pitchOffset;
        }
    }

    void handoff(double fromX, double fromY, double fromZ, double time) {
        double at = playout.sample(time);
        raw(at);
        offsetX = fromX - x;
        offsetY = fromY - y;
        offsetZ = fromZ - z;
        correctionStart = at;
        double speedSq = (double)current.vx()*current.vx() + (double)current.vy()*current.vy() + (double)current.vz()*current.vz();
        double ahead = offsetX*current.vx() + offsetY*current.vy() + offsetZ*current.vz();
        correctionTicks = Math.max(span, speedSq > 1e-8 ? 2*ahead/speedSq : 0);
        sample(time);
    }
    void sample(double time) {
        double at = playout.sample(time);
        raw(at);
        double elapsed = cursor(at) - cursor(correctionStart);
        double remaining = 1 - Math.min(1, Math.max(0, elapsed) / correctionTicks);
        x += offsetX * remaining;
        y += offsetY * remaining;
        z += offsetZ * remaining;
        double angleKeep = 1 - Math.min(1, Math.max(0, elapsed) / Math.min(2, span));
        yaw += (float)(yawOffset * angleKeep);
        pitch += (float)(pitchOffset * angleKeep);
    }

    private double cursor(double at) {
        if (stationary) return Math.min(at, currentTick);
        if (missile && at >= currentTick)
            return currentTick + FlightPlayout.missileLead(Math.max(0, at - predictionStart));
        return currentTick + Math.min(leadLimit, at - currentTick);
    }

    private void raw(double at) {
        int left = history.floor(at);
        WeaponEchoRow a = history.get(left);
        long from = history.tick(left);
        if (at >= from && left != history.newest()) {
            int right = history.next(left);
            WeaponEchoRow b = history.get(right);
            double fraction = (at - from) / (history.tick(right) - from);
            x = a.x() + (b.x()-a.x()) * fraction;
            y = a.y() + (b.y()-a.y()) * fraction;
            z = a.z() + (b.z()-a.z()) * fraction;
            yaw = Mth.rotLerp((float)fraction, a.yRot(), b.yRot());
            pitch = Mth.rotLerp((float)fraction, a.xRot(), b.xRot());
            return;
        }
        double dt = Math.max(-12, cursor(at) - from);
        x = a.x() + a.vx() * dt;
        y = a.y() + a.vy() * dt;
        z = a.z() + a.vz() * dt;
        yaw = a.yRot();
        pitch = a.xRot();
    }
}
