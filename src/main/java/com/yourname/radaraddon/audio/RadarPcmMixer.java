package com.yourname.radaraddon.audio;

import java.util.Arrays;
import java.util.Comparator;
import java.util.PriorityQueue;
import java.util.concurrent.locks.StampedLock;

/** Single writer. Coordinates in a Pose are relative to the listener from the SAME render frame. */
public final class RadarPcmMixer {
    public static final int RATE = 44100, BLOCK = 256, MAX_VOICES = 128;
    static final int RAMP = 220;
    public enum Group { COMBAT, LOOP, ALERT }

    public record Pose(double distance, double pan, double gain, double pitch) {
        public static Pose spatial(double dx, double dy, double dz, double rightX, double rightY,
                                   double rightZ, double gain, double pitch) {
            return spatial(null, dx, dy, dz, rightX, rightY, rightZ, gain, pitch);
        }
        static Pose spatial(Handle target, double dx, double dy, double dz, double rightX, double rightY,
                            double rightZ, double gain, double pitch) {
            double d = Math.sqrt(dx*dx + dy*dy + dz*dz);
            double side = (dx*rightX + dy*rightY + dz*rightZ) / Math.max(1, d);
            if (!Double.isFinite(side) || !Double.isFinite(d)) return null;
            double pan = Math.max(-1, Math.min(1, side));
            if (target == null) return new Pose(d, pan, gain, pitch);
            target.updatePose(d, pan, gain, pitch);
            return null;
        }
        public boolean valid() {
            return Double.isFinite(distance) && distance >= 0 && Double.isFinite(pan) && Math.abs(pan) <= 1
                    && Double.isFinite(gain) && gain >= 0 && Double.isFinite(pitch) && pitch > 0;
        }
    }

    /** Latest-value mailboxes avoid a backlog of stale render frames. Stops cannot be lost on overload. */
    public static final class Handle {
        final Group group;
        final boolean looping, doppler;
        final int repeatFrames;
        // The client is the only writer. The mixer reads optimistically and can keep the
        // preceding frame on contention. No per-frame pose allocations or waiting on either side.
        private final StampedLock poseLock = new StampedLock();
        private double distance, pan, gain, pitch;
        private volatile boolean stopped, done;
        private boolean recording;
        private volatile double savedCursor;
        private volatile boolean began;
        /** Preserve one-shot recording position across short bomb tracking gaps. */
        public void recording(Handle previous) {
            recording = true;
            if (previous != null) {
                savedCursor = previous.savedCursor;
                began = previous.began;
            }
        }
        public boolean began() { return began; }
        public boolean stopped() { return stopped; }
        public Handle(Group group, boolean looping, boolean doppler, int repeatTicks, Pose initial) {
            this.group = group;
            this.looping = looping;
            this.doppler = doppler;
            repeatFrames = Math.max(0, Math.min(3600, repeatTicks)) * (RATE / 20);
            if (initial == null || !initial.valid()) done = true;
            else updatePose(initial);
        }
        public void updatePose(Pose p) {
            if (p != null) updatePose(p.distance, p.pan, p.gain, p.pitch);
        }
        public void updatePose(double distance, double pan, double gain, double pitch) {
            if (!Double.isFinite(distance) || distance < 0 || !Double.isFinite(pan) || Math.abs(pan) > 1
                    || !Double.isFinite(gain) || gain < 0 || !Double.isFinite(pitch) || pitch <= 0) return;
            long stamp = poseLock.tryWriteLock();
            if (stamp == 0) return;
            this.distance = distance;
            this.pan = pan;
            this.gain = gain;
            this.pitch = pitch;
            poseLock.unlockWrite(stamp);
        }
        public void stop() { stopped = true; }
        public boolean active() { return !done && !stopped; }
        void finish() { done = true; }
    }

    static final class Voice {
        final Handle handle;
        final short[] data;
        final double volume, basePitch, range;
        final long due, order;
        double cursor, left, right, pitch, targetPitch, wantL, wantR, strength, previousDistance;
        double dl, dr, dp, lastL, lastR;
        long previousFrame, lastStamp;
        double factor = 1;
        int ramp, gap;
        Voice(Handle h, short[] data, double volume, double pitch, double range, long due, long order) {
            this.handle = h;
            cursor = h.savedCursor;
            this.data = data;
            this.volume = volume;
            this.basePitch = pitch;
            this.range = range;
            this.due = due;
            this.order = order;
        }

        void target(long frame) {
            long stamp = handle.poseLock.tryOptimisticRead();
            if (stamp != 0 && stamp == lastStamp && !handle.stopped && (!handle.doppler || frame-previousFrame < RATE/10)) return;
            double distance = handle.distance, pan = handle.pan, level = handle.gain, tone = handle.pitch;
            if (!handle.poseLock.validate(stamp)) return;
            double gain = handle.stopped ? 0 : Math.min(1, level * volume);
            if (range > 0) gain *= Math.max(0, 1 - distance / range);
            strength = gain;
            double theta = (pan + 1) * Math.PI / 4;
            double l = gain * Math.cos(theta), r = gain * Math.sin(theta);
            // Speed is between published poses, not consecutive audio buffers at the same pose.
            if (handle.doppler) {
                double speed = pitch == 0 || frame <= previousFrame ? 0 :
                        (previousDistance - distance) * RATE / (frame - previousFrame);
                factor = doppler(speed);
                previousDistance = distance;
                previousFrame = frame;
            }
            lastStamp = stamp;
            double next = Math.max(.125, Math.min(4, tone * basePitch)) * factor;
            if (pitch == 0) {
                pitch = next;
                if (handle.recording && cursor == 0) { left = l; right = r; }
            }
            if (wantL == l && wantR == r && targetPitch == next) return;
            wantL = l;
            wantR = r;
            targetPitch = next;
            ramp = RAMP;
            dl = (l - left) / ramp;
            dr = (r - right) / ramp;
            dp = (next - pitch) / ramp;
        }

        boolean mix(double[] outL, double[] outR, int start, int count) {
            if (pitch == 0) return !handle.stopped; // Writer was publishing the very first pose.
            for (int i = start; i < count; i++) {
                if (ramp > 0) {
                    left += dl;
                    right += dr;
                    pitch += dp;
                    if (--ramp == 0) { left = wantL; right = wantR; pitch = targetPitch; }
                }
                if (ramp == 0 && left == 0 && right == 0) {
                    if (handle.stopped) return false;
                    if (handle.recording) break;
                }
                if (gap > 0) { gap--; continue; }
                int pos = (int)cursor;
                double s = data[pos];
                double b = pos+1 < data.length ? data[pos+1] : handle.looping && handle.repeatFrames == 0 ? data[0] : 0;
                s += (b - s) * (cursor - pos);
                if (!handle.looping && !handle.recording) s *= Math.min(1, (data.length - cursor) / (64 * pitch));
                outL[i] += lastL = s * left;
                outR[i] += lastR = s * right;
                cursor += pitch;
                if (cursor >= data.length) {
                    if (!handle.looping) return false;
                    cursor %= data.length;
                    gap = handle.repeatFrames;
                }
            }
            return true;
        }
    }

    private final Voice[] live = new Voice[MAX_VOICES];
    private final PriorityQueue<Voice> delayed = new PriorityQueue<>(Comparator.comparingLong(v -> v.due));
    private final double[] left = new double[BLOCK], right = new double[BLOCK];
    private long frame, order;
    private int size;
    private double tailL, tailR;
    private boolean paused;

    static double doppler(double approach) {
        // Game-scale Mach 1 is 100 blocks/sec. This path is opt-in only.
        double v = Math.max(-60, Math.min(60, approach));
        return Math.max(.65, Math.min(1.45, 100 / (100 - v)));
    }

    void play(Handle h, short[] samples, double gain, double pitch, double range, long delayFrames) {
        if (!h.active() || samples == null || samples.length <= h.savedCursor || !Double.isFinite(gain) || gain < 0
                || !Double.isFinite(pitch) || pitch <= 0 || !Double.isFinite(range) || range < 0) {
            h.finish();
            return;
        }
        Voice v = new Voice(h, samples, gain, pitch, range, frame + Math.max(0, delayFrames), order++);
        if (delayFrames > 0) {
            if (delayed.size() >= 480) delayed.removeIf(pending -> !pending.handle.active());
            if (delayed.size() < (h.group == Group.ALERT ? 512 : 480)) delayed.add(v);
            else h.finish();
        } else admit(v);
    }

    private static boolean weaker(Voice a, Voice b) {
        if (a.handle.group != b.handle.group) return a.handle.group.ordinal() < b.handle.group.ordinal();
        if (a.strength != b.strength) return a.strength < b.strength;
        return a.order < b.order;
    }

    private void admit(Voice v) {
        if (!v.handle.active()) return;
        v.target(frame);
        if (size == MAX_VOICES) {
            int victim = -1;
            for (int i = 0; i < size; i++) {
                Voice old = live[i];
                if (old.handle.stopped) { victim = i; break; }
                if (old.handle.group != Group.ALERT && weaker(old, victim < 0 ? v : live[victim])) victim = i;
            }
            if (victim < 0) { v.handle.finish(); return; }
            // Decay the last displaced sample without spending an extra voice.
            tailL += live[victim].lastL;
            tailR += live[victim].lastR;
            remove(victim);
        }
        live[size++] = v;
    }

    private void remove(int i) {
        live[i].handle.finish();
        live[i] = live[--size];
        live[size] = null;
    }
    int voices() { return size; }
    boolean active() { return size != 0 || !delayed.isEmpty(); }
    long frame() { return frame; }
    void pause(boolean value) { paused = value; }
    double pitch(Handle h) {
        for (int i = 0; i < size; i++) if (live[i].handle == h) return live[i].pitch;
        return 0;
    }
    void clear() {
        while (size > 0) remove(size-1);
        while (!delayed.isEmpty()) delayed.remove().handle.finish();
        tailL = tailR = 0;
        frame = 0;
        paused = false;
    }

    void render(byte[] pcm, int frames) {
        if (paused) { Arrays.fill(pcm, 0, frames * 4, (byte)0); return; }
        while (!delayed.isEmpty()) {
            if (!delayed.peek().handle.active()) delayed.remove();
            else if (delayed.peek().due < frame + frames) admit(delayed.remove());
            else break;
        }
        for (int i = 0; i < frames; i++) {
            double fade = Math.max(0, 1 - (double)i / RAMP);
            left[i] = tailL * fade;
            right[i] = tailR * fade;
        }
        tailL = tailR = 0;
        for (int i = size-1; i >= 0; i--) {
            Voice v = live[i];
            v.target(frame);
            boolean keep = v.mix(left, right, (int)Math.max(0, v.due-frame), frames);
            if (v.handle.recording) {
                v.handle.savedCursor = v.cursor;
                if (v.cursor > 0) v.handle.began = true;
            }
            if (!keep) remove(i);
        }
        for (int i = 0; i < frames; i++) {
            int l = limit(left[i]), r = limit(right[i]);
            pcm[4*i] = (byte)l;
            pcm[4*i+1] = (byte)(l >> 8);
            pcm[4*i+2] = (byte)r;
            pcm[4*i+3] = (byte)(r >> 8);
        }
        frame += frames;
    }

    static int limit(double value) {
        double abs = Math.abs(value);
        if (abs > 29000) abs = 32767 - 3767 / (1 + (abs - 29000) / 3767);
        return (int)Math.round(Math.copySign(abs, value));
    }
}
