package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;
import java.util.Random;

/** Compare both cached suspension endpoints to independent, fresh solvers as the active grid changes. */
public final class TrackReuseChecks {
    public static void main(String[] args) {
        Random rng = new Random(109);
        int checked = 0;
        long checksum = 0;
        TrackChain chain = new TrackChain();
        for (int frame = 0; frame < 512; frame++) {
            WheelKind kind = (frame & 16) == 0 ? WheelKind.TRACK_LIGHT : WheelKind.TRACK_HEAVY;
            int n = 2 + ((frame / 17) % 13);
            double[] lift = new double[n];
            boolean[] skirt = new boolean[n];
            for (int i = 0; i < n; i++) {
                lift[i] = rng.nextDouble() * 2.0;
                skirt[i] = rng.nextBoolean();
            }
            int a = frame % 3, b = (frame / 4) % 4;
            TrackLoop loop = TrackLoop.of(kind, lift, a, 0, b, 0, lift[0], lift[n-1]);
            int cnt = TrackLoop.linkCount(kind, n, a, 0, b, 0);
            double d = frame * 0.27;
            chain.step(frame / 45.0, d, 12.15, 0.03);
            for (int repeat = 0; repeat < 2; repeat++) {
                double[] y = new double[cnt], z = new double[cnt], r = new double[cnt];
                loop.links(d, cnt, y, z, r);
                double[] yy = y.clone(), zz = z.clone(), rr = r.clone();
                int k = chain.apply(loop, kind, lift, a, 0, b, 0, lift[0], lift[n-1], skirt, d, cnt, y, z, r);
                int ref = TrackChain.offset(loop, kind, lift, a, 0, b, 0, lift[0], lift[n-1], skirt, d, cnt, yy, zz, rr,
                        chain.sagPx(kind, loop), chain.waveAmp(), chain.wavePhase());
                if (k != ref || !Arrays.equals(y, yy) || !Arrays.equals(z, zz) || !Arrays.equals(r, rr))
                    throw new AssertionError("Stale shape at frame " + frame);
                for (int i = 0; i < cnt; i++)
                    checksum = checksum * 31 + Double.doubleToLongBits(y[i]+z[i]+r[i]);
                checked += k;
            }
        }
        if (checked == 0) throw new AssertionError("No links exercised");
        System.out.println("Track reuse PASS links=" + checked + " checksum=" + checksum);
        measure();
    }

    private static void measure() {
        var counter = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        if (!counter.isThreadAllocatedMemorySupported()) return;
        counter.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        TrackChain chain = new TrackChain();
        WheelKind kind = WheelKind.TRACK_HEAVY;
        int n = 12, cnt = TrackLoop.linkCount(kind, n, 0, 0, 0, 0);
        double[][] lift = new double[23][n];
        TrackLoop[] loops = new TrackLoop[lift.length];
        for (int i = 0; i < loops.length; i++) {
            for (int j = 0; j < n; j++) lift[i][j] = Math.sin(i * 0.6 + j * 0.85);
            loops[i] = TrackLoop.of(kind, lift[i], 0, 0, 0, 0, lift[i][0], lift[i][n-1]);
        }
        double[] y = new double[cnt], z = new double[cnt], r = new double[cnt];
        boolean[] skirt = new boolean[n];
        Arrays.fill(skirt,true);
        int sum = 0, count = 0;
        long bytes = 0;
        for (int frame = 0; frame < 6000; frame++) {
            int idx = frame % loops.length;
            double[] u = lift[idx];
            TrackLoop loop = loops[idx];
            double d = frame * 0.27;
            chain.step(frame / 45.0, d, 12.15, 0.03);
            loop.links(d, cnt, y, z, r);
            long before = counter.getThreadAllocatedBytes(tid);
            sum += chain.apply(loop, kind, u, 0, 0, 0, 0, u[0], u[n-1], skirt, d, cnt, y, z, r);
            if (frame >= 2000) {
                bytes += counter.getThreadAllocatedBytes(tid) - before;
                count++;
            }
        }
        System.out.println("12-cell heavy row, changing geometry, TrackChain.apply only: bytes/call=" +
                (bytes / (double) count) + ", measurements=" + count + ", all links=" + sum);
    }
}
