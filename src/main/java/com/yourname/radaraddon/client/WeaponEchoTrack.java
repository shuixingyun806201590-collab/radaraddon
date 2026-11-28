package com.yourname.radaraddon.client;

import com.yourname.radaraddon.weaponecho.WeaponEchoRow;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/** Smooth the correction to the newest world-space sample over the observed send interval. */
final class WeaponEchoTrack {
    boolean farPass;
    WeaponEchoRow current;
    long currentTick, received;
    Entity proxy;
    double x, y, z, lastDrawX, lastDrawY, lastDrawZ;
    long lastDrawTime;
    float yaw, pitch;
    private double offsetX, offsetY, offsetZ;
    private float startYaw, startPitch;
    private double startTime, correctionStart, correctionTicks = 10;

    /** Travel between the last frame drawn by one renderer and the first frame drawn by the other. */
    static double handoffTicks(long elapsedNanos, double tickRate) {
        return Math.min(2, Math.max(0, elapsedNanos * 2e-8 * tickRate));
    }

    void update(WeaponEchoRow row, long tick, long local, double time) {
        if (current == null || current.typeId() != row.typeId()) {
            offsetX = offsetY = offsetZ = 0;
            startYaw = row.yRot();
            startPitch = row.xRot();
            proxy = null;
            correctionTicks = 10;
        } else {
            sample(time);
            correctionTicks = Math.max(1, Math.min(10, tick - currentTick));
            offsetX = x - row.x();
            offsetY = y - row.y();
            offsetZ = z - row.z();
            // If a late packet is behind the displayed point, pay down the error without reversing flight.
            double speedSquared = (double)row.vx()*row.vx() + (double)row.vy()*row.vy() + (double)row.vz()*row.vz();
            if (speedSquared > 1e-8) {
                double ahead = offsetX*row.vx() + offsetY*row.vy() + offsetZ*row.vz();
                correctionTicks = Math.max(correctionTicks, 2 * ahead / speedSquared);
            }
            startYaw = yaw;
            startPitch = pitch;
        }
        current = row;
        currentTick = tick;
        received = local;
        startTime = correctionStart = time;
    }

    void handoff(double fromX, double fromY, double fromZ, double time) {
        double age = Math.min(12, Math.max(0, time-startTime));
        offsetX = fromX - current.x() - current.vx()*age;
        offsetY = fromY - current.y() - current.vy()*age;
        offsetZ = fromZ - current.z() - current.vz()*age;
        correctionStart = time;
        double speedSq = (double)current.vx()*current.vx() + (double)current.vy()*current.vy() + (double)current.vz()*current.vz();
        double ahead = offsetX*current.vx() + offsetY*current.vy() + offsetZ*current.vz();
        correctionTicks = Math.max(3, speedSq > 1e-8 ? 2*ahead/speedSq : 0);
        sample(time);
    }
    void sample(double time) {
        double elapsed = Math.max(0, time - startTime);
        // Interest bands can change from one to ten ticks before the next packet arrives.
        double dt = Math.min(elapsed, 12);
        double fraction = Math.min(1, Math.max(0,startTime+dt-correctionStart) / correctionTicks);
        double remaining = 1 - fraction;
        x = current.x() + current.vx() * dt + offsetX * remaining;
        y = current.y() + current.vy() * dt + offsetY * remaining;
        z = current.z() + current.vz() * dt + offsetZ * remaining;
        yaw = Mth.rotLerp((float)fraction, startYaw, current.yRot());
        pitch = Mth.rotLerp((float)fraction, startPitch, current.xRot());
    }
}
