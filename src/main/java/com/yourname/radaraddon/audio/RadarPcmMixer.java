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
    public enum Bus { WEAPON_CORE, EXPLOSION_IMPACT, TAIL_REVERB, AMBIENT_BED }

    private static final int MAX_ITD = 26, HISTORY = 32;
    private static final int SMOOTH = RATE * 60 / 1000;
    private static final double ATTACK = 1 - Math.exp(-1.0 / (.005 * RATE));
    private static final double RELEASE = 1 - Math.exp(-1.0 / (.32 * RATE));
    private static final double SHADOW = pole(1800), BLAST = pole(1400);
    private static final double KNEE = 3767 / Math.tanh(.35);

    /** Propagation delay in sample frames. Call once per event, never per render frame. */
    public static long delayFrames(double meters) {
        return Double.isFinite(meters) && meters > 0 ? Math.round(meters / 340 * RATE) : 0;
    }

    static double cutoff(double distance) {
        if (distance <= 30) return 20000;
        if (distance >= 400) return 1200;
        return distance < 150 ? 20000 * Math.pow(3500. / 20000, (distance - 30) / 120)
                : 3500 * Math.pow(1200. / 3500, (distance - 150) / 250);
    }

    // Normalise the open end to unity for a transparent bypass, including the legacy recordings.
    private static double pole(double hz) {
        return hz >= 20000 ? 1 : Math.expm1(-2 * Math.PI * hz / RATE) / Math.expm1(-2 * Math.PI * 20000 / RATE);
    }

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
        private double distance, pan, gain, pitch, enclosureHz = 20000, rear;
        private long revision;
        private Bus bus = Bus.WEAPON_CORE;
        private boolean heavyBlast;
        int priority;
        private volatile boolean stopped, done;
        private boolean recording;
        private volatile double savedCursor;
        private volatile boolean began;
        private int phaseFrames;
        /** Restore the previous sample position across short tracking gaps. */
        public void recording(Handle previous) { recording(previous, 0); }
        public void recording(Handle previous, int phase) {
            phaseFrames = Math.max(0, phase);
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
            this.doppler = doppler && !looping && group != Group.LOOP;
            priority = group == Group.ALERT ? 0 : group == Group.LOOP ? 1 : 2;
            repeatFrames = Math.max(0, Math.min(3600, repeatTicks)) * (RATE / 20);
            if (initial == null || !initial.valid()) done = true;
            else updatePose(initial);
        }
        /** Set before enqueueing. The producer queue publishes the route to the audio thread. */
        public Handle route(Bus bus, int priority, boolean heavyBlast) {
            this.bus = java.util.Objects.requireNonNull(bus);
            this.priority = Math.max(0, Math.min(3, priority));
            this.heavyBlast = heavyBlast;
            return this;
        }
        public void acoustics(double enclosureHz, double rear) {
            if (!Double.isFinite(enclosureHz) || !Double.isFinite(rear)) return;
            long stamp = poseLock.tryWriteLock();
            if (stamp == 0) return;
            this.enclosureHz = Math.max(800, Math.min(20000, enclosureHz));
            this.rear = Math.max(0, Math.min(1, rear));
            poseLock.unlockWrite(stamp);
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
            revision++;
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
        final double[] ear = new double[HISTORY];
        int write, smoothing, blastAt = -1;
        double low, shelf, filter, filterGoal, df, rear, rearGoal, db;
        double skew, skewGoal, ds;
        long revision;
        boolean distant, blastPending;
        Voice(Handle h, short[] data, double volume, double pitch, double range, long due, long order) {
            this.handle = h;
            blastPending = h.heavyBlast;
            cursor = h.began ? h.savedCursor : h.phaseFrames % data.length;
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
            double occlusion = handle.enclosureHz, back = handle.rear;
            long poseRevision = handle.revision;
            if (!handle.poseLock.validate(stamp)) return;
            distant = !handle.recording && handle.priority >= 2 && distance >= 150;
            double alpha = pole(Math.min(occlusion, cutoff(distance)));
            double loss = .29 * back; // about -2.5 dB in the upper octave, behind the listener
            double delay = MAX_ITD * pan;
            if (pitch == 0) {
                filter = filterGoal = alpha;
                rear = rearGoal = loss;
                skew = skewGoal = delay;
            } else if (filterGoal != alpha || rearGoal != loss) {
                smoothing = SMOOTH;
                filterGoal = alpha;
                rearGoal = loss;
                df = (filterGoal - filter) / SMOOTH;
                db = (rearGoal - rear) / SMOOTH;
            }
            double gain = handle.stopped ? 0 : Math.min(1, level * volume);
            if (range > 0) gain *= Math.max(0, 1 - distance / range);
            strength = gain;
            double theta = (pan + 1) * Math.PI / 4;
            double l = gain * Math.cos(theta), r = gain * Math.sin(theta);
            // Speed is between published poses, not consecutive audio buffers at the same pose.
            if (handle.doppler && (poseRevision != revision || frame-previousFrame >= RATE/10)) {
                revision = poseRevision;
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
                if (handle.recording && handle.phaseFrames == 0 && !handle.looping && cursor == 0) { left = l; right = r; }
            }
            if (wantL == l && wantR == r && targetPitch == next && skewGoal == delay) return;
            skewGoal = delay;
            wantL = l;
            wantR = r;
            targetPitch = next;
            ramp = RAMP;
            dl = (l - left) / ramp;
            dr = (r - right) / ramp;
            dp = (next - pitch) / ramp;
            ds = (skewGoal - skew) / ramp;
        }

        boolean mix(double[] outL, double[] outR, int start, int count) {
            if (pitch == 0) return !handle.stopped; // Writer was publishing the very first pose.
            for (int i = start; i < count; i++) {
                if (ramp > 0) {
                    left += dl;
                    right += dr;
                    pitch += dp;
                    skew += ds;
                    if (--ramp == 0) { left = wantL; right = wantR; pitch = targetPitch; skew = skewGoal; }
                }
                if (ramp == 0 && left == 0 && right == 0) {
                    if (handle.stopped) return false;
                    if (handle.recording) break;
                }
                if (smoothing > 0) {
                    filter += df;
                    rear += db;
                    if (--smoothing == 0) { filter = filterGoal; rear = rearGoal; }
                }
                double s = 0;
                if (gap == 0) {
                    int pos = (int)cursor;
                    s = data[pos];
                    double b = pos+1 < data.length ? data[pos+1] : handle.looping && handle.repeatFrames == 0 ? data[0] : 0;
                    s += (b - s) * (cursor - pos);
                    if (!handle.looping && !handle.recording) s *= Math.min(1, (data.length - cursor) / (64 * pitch));
                }
                if (blastPending && strength > 0 && Math.abs(s) > 8) {
                    blastAt = i;
                    blastPending = false;
                }
                double l = s * left, r = s * right;
                if (!handle.recording) {
                    low += filter * (s - low);
                    shelf += SHADOW * (low - shelf);
                    double direct = low - rear * (low - shelf);
                    double delay = Math.abs(skew);
                    // One ring for the shaded far ear. The signed fractional tap crosses zero
                    // continuously on a left/right handoff. The near ear is never delayed.
                    double shaded = direct - (.4 / MAX_ITD) * delay * (direct - shelf);
                    ear[write] = shaded * (skew > 0 ? left : right);
                    int whole = (int)delay;
                    int tap = (write - whole) & (HISTORY - 1);
                    double far = ear[tap] + (ear[(tap-1) & (HISTORY-1)] - ear[tap]) * (delay-whole);
                    write = (write+1) & (HISTORY-1);
                    l = skew > 0 ? far : direct * left;
                    r = skew < 0 ? far : direct * right;
                }
                outL[i] += lastL = l;
                outR[i] += lastR = r;
                if (gap > 0) {
                    if (--gap == 0 && !handle.looping) return false;
                    continue;
                }
                cursor += pitch;
                if (cursor >= data.length) {
                    if (!handle.looping) {
                        if (handle.recording || skew == 0) return false;
                        gap = MAX_ITD; // finish the delayed far-ear tail before releasing the voice
                        continue;
                    }
                    cursor %= data.length;
                    gap = handle.repeatFrames;
                }
            }
            return true;
        }
    }

    private final Voice[] live = new Voice[MAX_VOICES];
    private final PriorityQueue<Voice> delayed = new PriorityQueue<>(Comparator.comparingLong(v -> v.due));
    // Four stereo buses and a separate side-chain return for quiet, distant layers.
    private static final int CORE = Bus.WEAPON_CORE.ordinal(), IMPACT = Bus.EXPLOSION_IMPACT.ordinal();
    private static final int TAIL = Bus.TAIL_REVERB.ordinal(), BED = Bus.AMBIENT_BED.ordinal();
    private static final int DISTANT = Bus.values().length;
    private final double[][] left = new double[DISTANT+1][BLOCK], right = new double[DISTANT+1][BLOCK];
    private double duck, lowL, lowR;
    private int blast;
    private long frame, order;
    private int size;
    private double tailL, tailR;
    private boolean paused;

    static double doppler(double approach) {
        // Game-scale Mach 1 is 100 blocks/sec. This path is opt-in only.
        if (!Double.isFinite(approach)) return 1;
        double v = Math.max(-60, Math.min(60, approach));
        return Math.max(.65, Math.min(1.45, 100 / (100 - v)));
    }

    void play(Handle h, short[] samples, double gain, double pitch, double range, long delayFrames) {
        if (!h.active() || samples == null || samples.length <= h.savedCursor || !Double.isFinite(gain) || gain < 0
                || !Double.isFinite(pitch) || pitch <= 0 || !Double.isFinite(range) || range < 0) {
            h.finish();
            return;
        }
        long due = frame + Math.min(Long.MAX_VALUE - frame, Math.max(0, delayFrames));
        Voice v = new Voice(h, samples, gain, pitch, range, due, order++);
        if (delayFrames > 0) {
            int cap = h.priority == 0 ? 512 : 480;
            if (delayed.size() >= cap) {
                Voice victim = null;
                for (Voice pending : delayed) {
                    if (!pending.handle.active()) { victim = pending; break; }
                    if (pending.handle.priority > h.priority && (victim == null || weaker(pending, victim)))
                        victim = pending;
                }
                if (victim == null) { h.finish(); return; }
                delayed.remove(victim);
                victim.handle.finish();
            }
            delayed.add(v);
        } else admit(v);
    }

    private static boolean weaker(Voice a, Voice b) {
        if (a.handle.priority != b.handle.priority) return a.handle.priority > b.handle.priority;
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
    // Keep the output clock moving after the last transient. Even a full envelope falls
    // below 1.2% within 1.42 s, then the device writer may park until the next event.
    boolean releasing() { return blast > 0 || duck > .012; }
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
        duck = lowL = lowR = 0;
        blast = 0;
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
        for (int bus = 0; bus < left.length; bus++) {
            Arrays.fill(left[bus], 0, frames, 0);
            Arrays.fill(right[bus], 0, frames, 0);
        }
        for (int i = 0; i < frames; i++) {
            double fade = Math.max(0, 1 - (double)i / RAMP);
            left[TAIL][i] = tailL * fade;
            right[TAIL][i] = tailR * fade;
        }
        tailL = tailR = 0;
        int blastAt = frames;
        for (int i = size-1; i >= 0; i--) {
            Voice v = live[i];
            v.target(frame);
            int bus = v.distant ? DISTANT : v.handle.bus.ordinal();
            boolean keep = v.mix(left[bus], right[bus], (int)Math.max(0, v.due-frame), frames);
            if (v.blastAt >= 0) {
                blastAt = Math.min(blastAt, v.blastAt);
                v.blastAt = -1;
            }
            if (v.handle.recording) {
                v.handle.savedCursor = v.cursor;
                if (v.cursor > 0) v.handle.began = true;
            }
            if (!keep) remove(i);
        }
        for (int i = 0; i < frames; i++) {
            double peak = Math.max(Math.max(Math.abs(left[CORE][i]), Math.abs(right[CORE][i])),
                    Math.max(Math.abs(left[IMPACT][i]), Math.abs(right[IMPACT][i])));
            double want = Math.max(0, Math.min(1, (peak - 1000) / 8000));
            duck += (want - duck) * (want > duck ? ATTACK : RELEASE);
            double bed = 1 - .70 * duck; // at most 10.46 dB, linked in stereo
            double lMix = left[CORE][i] + left[IMPACT][i] + left[TAIL][i] + (left[BED][i] + left[DISTANT][i]) * bed;
            double rMix = right[CORE][i] + right[IMPACT][i] + right[TAIL][i] + (right[BED][i] + right[DISTANT][i]) * bed;
            // Let the initial crack through. Close over 15 ms, hold, then reopen over 400 ms.
            if (i == blastAt) blast = RATE;
            lowL += BLAST * (lMix - lowL);
            lowR += BLAST * (rMix - lowR);
            if (blast > 0) {
                double amount = .79 * Math.min(1, Math.min((RATE-blast)/(.015*RATE), blast/(.4*RATE)));
                lMix += amount * (lowL-lMix);
                rMix += amount * (lowR-rMix);
                blast--;
            }
            int l = limit(lMix), r = limit(rMix);
            pcm[4*i] = (byte)l;
            pcm[4*i+1] = (byte)(l >> 8);
            pcm[4*i+2] = (byte)r;
            pcm[4*i+3] = (byte)(r >> 8);
        }
        if (!active() && !releasing()) duck = lowL = lowR = 0;
        frame += frames;
    }

    static int limit(double value) {
        if (!Double.isFinite(value)) return 0;
        double abs = Math.abs(value);
        if (abs > 29000) {
            double knee = 1 - 1 / (1 + (abs - 29000) / 3767);
            abs = 29000 + KNEE * Math.tanh(.35 * knee);
        }
        return (int)Math.round(Math.copySign(abs, value));
    }
}
