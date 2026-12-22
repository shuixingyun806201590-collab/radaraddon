package com.yourname.radaraddon.client.perf;

import java.util.Arrays;

/** Render-thread only. Train on real submissions, never duplicate a draw or wait for GPU readback. */
public final class UploadTuner {
    private static final int SAMPLES = 9;
    private final Lane[] lanes = new Lane[18]; // 64 bytes through 8 MiB and larger

    public Lane lane(int bytes) {
        int i = Math.max(0, Math.min(lanes.length - 1, 25 - Integer.numberOfLeadingZeros(bytes)));
        if (lanes[i] == null) lanes[i] = new Lane();
        return lanes[i];
    }

    public int selectedMask() {
        int mask = 0;
        for (int i = 0; i < lanes.length; i++)
            if (lanes[i] != null && lanes[i].preferred) mask |= 1 << i;
        return mask;
    }

    public static final class Lane {
        private final long[] baseline = new long[SAMPLES], candidate = new long[SAMPLES];
        private final long[] scratch = new long[SAMPLES];
        private int ordinary, alternative, calls, failures, cooldown, nextOrdinary, nextAlternative;
        private boolean preferred;
        private long namedRetryAt;

        public boolean chooseAt(long now) {
            return (namedRetryAt == 0 || now - namedRetryAt >= 0) && choose();
        }

        public void staticResult(boolean named, long cost, long now) {
            if (named && cost >= 8_000_000L) namedRetryAt = now + 1_000_000_000L;
            else if (!named && cost >= 8_000_000L) namedRetryAt = 0;
        }

        public boolean choose() { return choose(false); }

        boolean choose(boolean retry) {
            if (cooldown > 0) { cooldown--; return false; }
            if (retry && alternative > 0) return true;
            if (ordinary < SAMPLES || alternative < SAMPLES) return ordinary > alternative;
            // Recheck even after settling. Odd period avoids lockstep with rotating buffers.
            return (++calls % 61 == 0) != preferred;
        }

        public void unavailable() {
            if (++failures >= 3) {
                failures = 0;
                preferred = false;
                cooldown = 90;
                ordinary = alternative = calls = nextOrdinary = nextAlternative = 0;
            }
        }

        public void record(boolean fast, int bytes, long ns) {
            if (bytes <= 0 || ns < 0) return;
            // Normalize within each size class. Ignore timer granularity below one ns.
            long score = Math.max(1L, Math.min(ns, 1_000_000_000L) * 65536L / bytes);
            if (fast) {
                failures = 0;
                candidate[nextAlternative] = score;
                nextAlternative = (nextAlternative + 1) % SAMPLES;
                if (alternative < SAMPLES) alternative++;
            } else {
                baseline[nextOrdinary] = score;
                nextOrdinary = (nextOrdinary + 1) % SAMPLES;
                if (ordinary < SAMPLES) ordinary++;
            }
            if (alternative < SAMPLES || ordinary < SAMPLES) return;
            if ((calls & 7) != 0) return;
            long regular = cost(baseline), trial = cost(candidate);
            // Switch only on a clear win, return to vanilla on a sustained regression.
            preferred = trial * 100 < regular * (preferred ? 105 : 92);
        }

        private long cost(long[] values) {
            System.arraycopy(values, 0, scratch, 0, SAMPLES);
            Arrays.sort(scratch);
            // A lone stall is noisy. Repeated stalls in a nine-draw window can
            // outweigh up to a 2x difference in median cost, never an unbounded spike.
            long median = scratch[SAMPLES / 2];
            return 3*median + Math.min(5*median,scratch[SAMPLES-2]);
        }
    }
}
