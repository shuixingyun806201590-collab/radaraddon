package com.yourname.radaraddon.client;

import com.yourname.radaraddon.bread.BombWhistleTier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.UUID;

/** Single audio-thread owner of all sample cursors. No game or device dependency. */
final class BombWhistlePcmMixer {
    static final int RATE = 44100, BLOCK = 256, MAX_VOICES = 128, MAX_BOOMS = 16;
    private static final int SLEW = 220, MAX_HISTORY = MAX_VOICES * 4;
    record Key(UUID id, boolean incoming) {}
    record Target(double gain, double pan, double pitch, BombWhistleTier tier) {}

    // One stable seed per physical bomb, regardless of position source or track handoff.
    private static long seed(UUID id) {
        long x = id.getMostSignificantBits() ^ Long.rotateLeft(id.getLeastSignificantBits(), 29);
        x = (x ^ (x >>> 30)) * 0xbf58476d1ce4e5b9L;
        x = (x ^ (x >>> 27)) * 0x94d049bb133111ebL;
        return x ^ (x >>> 31);
    }

    static int offset(UUID id, boolean incoming) {
        return (int) ((seed(id) & 0xffffffffL) % (RATE * (incoming ? 90 : 24) / 1000));
    }

    static double detune(UUID id) {
        return .98 + .04 * ((seed(id) >>> 32) / 4294967295.0);
    }

    static double incomingPitch(double tuning, double descent, double distance) {
        double speed = Math.max(0, Math.min(1, (descent-80)/80));
        double near = Math.max(0, Math.min(1, (160-distance)/120));
        double rise = .04 * speed*speed*(3-2*speed) * near*near*(3-2*near);
        return limitPitch(true, tuning + rise);
    }

    static double carrierPitch(double tuning) {
        return Math.max(.98, Math.min(1.02, tuning));
    }

    static double limitPitch(boolean incoming, double pitch) {
        return incoming ? Math.max(.96, Math.min(1.06, pitch)) : carrierPitch(pitch);
    }

    record Start(UUID id, int role) {}
    interface Clips { short[] get(int index); }
    static final short[] EMPTY = new short[0];

    private final Clips clips;
    private final Map<Key, Voice> history = new LinkedHashMap<>(32, .75f, true);
    private final ArrayList<Voice> voices = new ArrayList<>();
    private final double[] left = new double[BLOCK], right = new double[BLOCK];
    private int booms;

    BombWhistlePcmMixer(Clips clips) { this.clips = clips; }

    private static final class Voice {
        final short[] samples;
        final boolean boom;
        final UUID id;
        final int role;
        int ramp;
        double cursor, pitch, targetPitch, stepPitch;
        boolean finished, active, started;
        double left, right, wantL, wantR, stepL, stepR;

        Voice(short[] samples, UUID id, int role) {
            this.samples = samples; this.id=id; this.role=role; this.boom=role>=2;
            finished = samples.length == 0;
            if (!finished && !boom) cursor = offset(id, role == 1) % samples.length;
        }

        void target(double gain, double pan, double tone) {
            if (pitch == 0) pitch = tone;
            double theta = (pan + 1) * Math.PI / 4;
            double l = gain * Math.cos(theta), r = gain * Math.sin(theta);
            if (l == wantL && r == wantR && tone == targetPitch) return;
            wantL = l; wantR = r;
            targetPitch = tone;
            stepPitch = (tone - pitch) / SLEW;
            ramp = SLEW;
            stepL = (l-left)/SLEW; stepR = (r-right)/SLEW;
        }

        void add(double[] outL, double[] outR, int frames, List<Start> starts) {
            for (int i=0; i<frames; ++i) {
                if (ramp > 0) {
                    left += stepL; right += stepR; pitch += stepPitch;
                    if (--ramp == 0) { left = wantL; right = wantR; pitch = targetPitch; }
                }
                if (left == 0 && right == 0 && ramp == 0) break;
                if (!started) {
                    started=true;
                    if (starts!=null) starts.add(new Start(id,role));
                }
                int pos = (int) cursor;
                double a = samples[pos];
                double b = pos+1 < samples.length ? samples[pos+1] : role == 1 ? samples[0] : 0;
                double sample = a + (b-a) * (cursor-pos);
                outL[i] += sample * left;
                outR[i] += sample * right;
                cursor += pitch;
                if (cursor >= samples.length) {
                    if (role != 1) { finished = true; break; }
                    cursor %= samples.length;
                }
            }
        }
    }

    void sync(Map<Key,Target> targets) {
        for (var entry : history.entrySet())
            if (entry.getValue().active && !targets.containsKey(entry.getKey())) entry.getValue().target(0,0,entry.getValue().pitch);
        for (var entry : targets.entrySet()) {
            Target target = entry.getValue();
            Voice voice = history.get(entry.getKey());
            if (voice == null) {
                if (target.gain == 0) continue;
                if (!makeRoom(targets)) continue;
                int role = entry.getKey().incoming ? 1 : 0;
                // Slots 2..4 are the three independent one-shot bands.
                int band = target.tier.wire - 1;
                int index = (band == 0 ? 0 : 3 + 2 * band) + role;
                voice = new Voice(clips.get(index),entry.getKey().id(),role);
                history.put(entry.getKey(),voice);
            }
            if (voice.finished) continue;
            if (!voice.active && voices.size() - booms >= MAX_VOICES) continue;
            voice.target(target.gain,target.pan,limitPitch(entry.getKey().incoming, target.pitch));
            if (!voice.active && target.gain > 0) activate(voice);
        }
    }

    private boolean makeRoom(Map<Key,Target> targets) {
        if (history.size() < MAX_HISTORY) return true;
        var it = history.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (!e.getValue().active && !targets.containsKey(e.getKey())) { it.remove(); return true; }
        }
        return false;
    }

    void boom(int band, double gain, double pan) {
        if (booms >= MAX_BOOMS || gain <= 0) return;
        Voice voice = new Voice(clips.get(2+band),null,2+band);
        if (voice.finished) return;
        voice.target(gain,pan,1);
        activate(voice);
        booms++;
    }

    private void activate(Voice v) { voices.add(v); v.active = true; }
    boolean active() { return !voices.isEmpty(); }

    void render(byte[] pcm, int frames,List<Start> starts) {
        Arrays.fill(left,0,frames,0);
        Arrays.fill(right,0,frames,0);
        for (int i=voices.size()-1; i>=0; --i) {
            Voice v = voices.get(i);
            v.add(left,right,frames,starts);
            if (v.finished || (v.ramp == 0 && v.wantL == 0 && v.wantR == 0)) {
                v.active = false;
                voices.remove(i);
                if (v.boom) booms--;
            }
        }
        for (int i=0; i<frames; ++i) {
            int l = limit(left[i]), r = limit(right[i]);
            pcm[4*i]=(byte)l; pcm[4*i+1]=(byte)(l>>8);
            pcm[4*i+2]=(byte)r; pcm[4*i+3]=(byte)(r>>8);
        }
    }

    // Preserve quiet recordings exactly. A soft knee prevents overload from overlapping legitimate events.
    private static int limit(double value) {
        double abs = Math.abs(value);
        if (abs > 29000) {
            double knee = 1 - 1 / (1 + (abs-29000)/3767);
            abs = 29000 + (3767 / Math.tanh(.35)) * Math.tanh(.35 * knee);
        }
        return (int)Math.round(Math.copySign(abs,value));
    }

    void discardBooms() {
        for (Iterator<Voice> it=voices.iterator(); it.hasNext();) if (it.next().boom) it.remove();
        booms=0;
    }
    void clear() { history.clear(); voices.clear(); booms=0; }
}
