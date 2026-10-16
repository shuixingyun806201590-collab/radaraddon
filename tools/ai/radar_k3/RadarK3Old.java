package com.yourname.radaraddon.sensor;

/** Old kernel only: a beam stored as a sphere on the aim point, and a dome stored as a ball. */
public final class RadarK3Old {
    private RadarK3Old() {}

    public static void main(String[] args) {
        int fails = 0;
        double[] band = find();
        if (band == null) {
            System.out.println("FAIL old kernel found no SNR pair");
            System.exit(1);
        }
        double y = band[0];
        double r = band[1];
        fails += expectDrop("OLD A", 0, y, 0, new SensorJamSource(7L, 0, y, 0, 2.4, 480), r);
        fails += expectDrop("OLD D", 300, y, 0, new SensorJamSource(9L, 0, y, 0, 3.2, 480), r);
        if (fails == 0) System.out.println("PASS old jam demo");
        else System.out.println("FAIL old jam demo " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }

    private static double[] find() {
        for (double y : new double[] {70, 100, 140, 180}) {
            for (double range = 250; range <= 5000; range += 250) {
                float clean = peak(0, y, 0, null, range);
                float jammed = peak(0, y, 0, new SensorJamSource(7L, 0, y, 0, 2.4, 480), range);
                if (clean > 2f && clean < 50f && jammed > 0f && jammed < clean) {
                    System.out.println("old snr band y=" + y + " r=" + range + " clean=" + clean + " jammed=" + jammed);
                    return new double[] {y, range};
                }
            }
        }
        return null;
    }

    private static int expectDrop(String name, double rx, double ry, double rz, SensorJamSource jam, double range) {
        float clean = peak(rx, ry, rz, null, range);
        float jammed = peak(rx, ry, rz, jam, range);
        if (!(clean > 0f && jammed >= 0f && jammed < clean)) {
            System.out.println("FAIL " + name + " clean=" + clean + " jammed=" + jammed);
            return 1;
        }
        System.out.println(name + " clean=" + clean + " jammed=" + jammed + " ratio<1");
        return 0;
    }

    private static float peak(double rx, double ry, double rz, SensorJamSource jam, double range) {
        RadarQuery q = new RadarQuery();
        q.ox = rx;
        q.oy = ry;
        q.oz = rz;
        q.headingDeg = 0;
        q.halfAzDeg = 180;
        q.halfElDeg = 80;
        q.elBelowDeg = 80;
        q.maxRange = 8000;
        q.minRange = 16;
        q.peakPower = 1;
        q.gain = 28;
        q.lambda = 0.10;
        q.rayBudget = 8;
        q.ownId = 1L;
        q.seaLevel = 63;
        q.detectSnr = 0.2;
        q.cfarK = 0;
        q.mode = RadarQueryMode.RWS;
        SensorBody body = new SensorBody(2L, rx + range, ry, rz, 0, 0, 0, 20, 16, 40, 0,
                SensorAabbFaces.box(20, 16, 40), false, false, false, "ship");
        SensorJamSource[] jams = jam == null ? new SensorJamSource[0] : new SensorJamSource[] {jam};
        SensorSnapshot snap = new SensorSnapshot(0, 1, 1, 1, 0, 1, 63, new SensorBody[] {body},
                SensorHeightGrid.empty(63), jams);
        RadarSpan span = RadarKernelWork.query(snap, q).spanOf(2L);
        return span == null ? -1f : span.peakPower;
    }
}
