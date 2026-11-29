package com.yourname.radaraddon.client;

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
    record Target(double gain, double pan) {}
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
        final short[] first, loop;
        final boolean boom;
        final UUID id;
        final int role;
        int cursor, ramp;
        boolean inLoop, finished, active, started;
        double left, right, wantL, wantR, stepL, stepR;

        Voice(short[] first, short[] loop, UUID id, int role) {
            this.first = first; this.loop = loop; this.id=id; this.role=role; this.boom=role>=2;
            finished = first.length == 0;
        }

        void target(double gain, double pan) {
            double theta = (pan + 1) * Math.PI / 4;
            double l = gain * Math.cos(theta), r = gain * Math.sin(theta);
            if (l == wantL && r == wantR) return;
            wantL = l; wantR = r; ramp = SLEW;
            stepL = (l-left)/SLEW; stepR = (r-right)/SLEW;
        }

        void add(double[] outL, double[] outR, int frames, List<Start> starts) {
            short[] data = inLoop ? loop : first;
            for (int i=0; i<frames; ++i) {
                if (ramp > 0) {
                    left += stepL; right += stepR;
                    if (--ramp == 0) { left = wantL; right = wantR; }
                }
                if (left == 0 && right == 0 && ramp == 0) break;
                if (!started) {
                    started=true;
                    if (starts!=null) starts.add(new Start(id,role));
                }
                short sample = data[cursor++];
                outL[i] += sample * left;
                outR[i] += sample * right;
                if (cursor == data.length) {
                    if (loop.length == 0) { finished = true; break; }
                    inLoop = true; data = loop; cursor = 0;
                }
            }
        }
    }

    void sync(Map<Key,Target> targets) {
        for (var entry : history.entrySet())
            if (entry.getValue().active && !targets.containsKey(entry.getKey())) entry.getValue().target(0,0);
        for (var entry : targets.entrySet()) {
            Target target = entry.getValue();
            Voice voice = history.get(entry.getKey());
            if (voice == null) {
                if (target.gain == 0) continue;
                if (!makeRoom(targets)) continue;
                boolean incoming = entry.getKey().incoming;
                voice = new Voice(clips.get(incoming ? 1 : 0), incoming ? clips.get(2) : EMPTY, entry.getKey().id(), incoming ? 1 : 0);
                history.put(entry.getKey(),voice);
            }
            if (voice.finished) continue;
            voice.target(target.gain,target.pan);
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
        Voice voice = new Voice(clips.get(3+band),EMPTY,null,2+band);
        if (voice.finished) return;
        voice.target(gain,pan);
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
        if (abs > 29000) abs = 32767 - 3767 / (1 + (abs-29000)/3767);
        return (int)Math.round(Math.copySign(abs,value));
    }

    void discardBooms() {
        for (Iterator<Voice> it=voices.iterator(); it.hasNext();) if (it.next().boom) it.remove();
        booms=0;
    }
    void clear() { history.clear(); voices.clear(); booms=0; }
}
