package com.yourname.radaraddon.sensor;

import java.lang.reflect.Method;
import java.util.Arrays;

/** Ring, near-hit, and timing probes. Compiles against either kernel. */
public final class RadarK2Ring {
    private RadarK2Ring() {}

    public static void main(String[] args) throws Exception {
        String mode = args.length == 0 ? "ring" : args[0];
        if ("ring".equals(mode)) {
            String msg = ringReport();
            System.out.println(msg);
            if (!msg.startsWith("PASS 2a")) System.exit(1);
        } else if ("near".equals(mode)) {
            System.out.println(near());
        } else if ("time".equals(mode)) {
            System.out.println(time());
        } else {
            System.out.println("unknown " + mode);
            System.exit(2);
        }
    }

    public static String ringReport() {
        SensorSnapshot snap = ring(5000.0, 7000.0);
        String a = check("fan48", RadarKernelWork.query(snap, query(48, true)));
        String b = check("pencil48", RadarKernelWork.query(snap, query(48, false)));
        String c = check("fan24", RadarKernelWork.query(snap, query(24, true)));
        String d = check("fan8", RadarKernelWork.query(snap, query(8, true)));
        if (a != null || b != null) {
            return "FAIL 2a\n" + line(a) + line(b) + line(c) + line(d);
        }
        if (c != null || d != null) {
            return "PASS 2a\nFAIL 2b\n" + (c == null ? "" : c + "\n") + (d == null ? "" : d);
        }
        return "PASS 2a\nPASS 2b";
    }

    private static String line(String msg) {
        return msg == null ? "" : msg + "\n";
    }

    public static String near() throws Exception {
        SensorSnapshot snap = nearMountain();
        RadarQuery q = query(48, false);
        q.headingDeg = 3.75;
        q.halfAzDeg = 3.0;
        Method grown = find("firstHit", 7);
        Method equal = find("firstHit", 6);
        double hit;
        if (grown != null) {
            Method planM = RadarKernelWork.class.getMethod("clutterPlan", RadarQuery.class, int.class);
            Object plan = planM.invoke(null, q, 48);
            int steps = plan.getClass().getField("stepsPerRay").getInt(plan);
            double base = plan.getClass().getField("baseStep").getDouble(plan);
            double growth = plan.getClass().getField("growth").getDouble(plan);
            grown.setAccessible(true);
            hit = (double) grown.invoke(null, snap, q, 3.75, 0.0, steps, base, growth);
        } else {
            equal.setAccessible(true);
            hit = (double) equal.invoke(null, snap, q, 3.75, 0.0, 47, 16.0);
        }
        return "hit=" + hit;
    }

    public static String time() {
        SensorSnapshot sea = SensorSnapshot.empty(0);
        SensorSnapshot hill = ring(5000.0, 7000.0);
        RadarQuery seaQ = query(48, false);
        RadarQuery hillQ = query(48, true);
        RadarQuery stt = query(48, false);
        stt.mode = RadarQueryMode.STT;
        stt.halfAzDeg = 5.0;
        StringBuilder out = new StringBuilder();
        out.append("sea ").append(bench(sea, seaQ)).append('\n');
        out.append("ring ").append(bench(hill, hillQ)).append('\n');
        out.append("stt ").append(bench(sea, stt));
        return out.toString();
    }

    private static String bench(SensorSnapshot snap, RadarQuery q) {
        for (int i = 0; i < 200; i++) RadarKernelWork.query(snap, q);
        long[] ns = new long[1000];
        for (int i = 0; i < ns.length; i++) {
            long t0 = System.nanoTime();
            RadarKernelWork.query(snap, q);
            ns[i] = System.nanoTime() - t0;
        }
        Arrays.sort(ns);
        return "median=" + ns[499] + " p95=" + ns[949];
    }

    private static String check(String name, RadarFrame frame) {
        int[] bin = new int[48];
        int[] pwr = new int[48];
        Arrays.fill(bin, -1);
        int n = 0;
        for (ClutterSample s : frame.clutter) {
            n++;
            int a = s.az();
            if (bin[a] < 0 || s.pwr() > pwr[a]) {
                bin[a] = s.rng();
                pwr[a] = s.pwr();
            }
        }
        int want = -1;
        int missing = 0;
        for (int a = 0; a < 48; a++) {
            if (bin[a] < 0) missing++;
            else if (want < 0) want = bin[a];
            else if (bin[a] != want) return name + " split bin " + want + " vs " + bin[a] + " samples " + n;
        }
        if (missing > 0) return name + " missing " + missing + " bins, have " + want + " samples " + n;
        if (want < 15) return name + " bin " + want + " < 15 samples " + n;
        return null;
    }

    static RadarQuery query(int budget, boolean fan) {
        RadarQuery q = new RadarQuery();
        q.oy = 80;
        q.seaLevel = 63;
        q.halfAzDeg = 180;
        q.rayBudget = budget;
        q.maxRange = 8000;
        q.dwellPaint = false;
        q.pitchDeg = 0;
        q.lookDown = false;
        q.elPattern = fan ? RadarQuery.EL_FAN : RadarQuery.EL_PENCIL;
        return q;
    }

    static SensorSnapshot ring(double r0, double outer) {
        int sea = 63;
        int half = 900;
        int side = half * 2 + 1;
        short[] h = new short[side * side];
        short high = (short) (sea + 60 + 1);
        for (int cz = 0; cz < side; cz++) {
            for (int cx = 0; cx < side; cx++) {
                double x = (cx - half) * 8.0 + 4.0;
                double z = (cz - half) * 8.0 + 4.0;
                double r = Math.hypot(x, z);
                if (r >= r0 && r <= outer) h[cz * side + cx] = high;
            }
        }
        return new SensorSnapshot(0, 1, 0, 0, 0, 1, sea, new SensorBody[0],
                new SensorHeightGrid(0, 0, half, sea, h), new SensorJamSource[0]);
    }

    private static SensorSnapshot nearMountain() {
        int sea = 63;
        int half = 20;
        int side = half * 2 + 1;
        short[] h = new short[side * side];
        short high = (short) (200 + 1);
        for (int cz = 0; cz < side; cz++) {
            for (int cx = 0; cx < side; cx++) {
                double x = (cx - half) * 8.0 + 4.0;
                double z = (cz - half) * 8.0 + 4.0;
                if (x >= 40 && x <= 100 && Math.abs(z) <= 40) h[cz * side + cx] = high;
            }
        }
        return new SensorSnapshot(0, 1, 0, 0, 0, 1, sea, new SensorBody[0],
                new SensorHeightGrid(0, 0, half, sea, h), new SensorJamSource[0]);
    }

    private static Method find(String name, int arity) {
        for (Method m : RadarKernelWork.class.getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == arity) return m;
        }
        return null;
    }
}
