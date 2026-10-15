package com.yourname.radaraddon.sensor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * K1 golden scenarios. Prints one JSON object on stdout. Notes go to stderr.
 * Calls production methods only. Does not reimplement the radar equation.
 */
public final class RadarK1Golden {
    private static final long SEED = 20261015L;
    private static final int TICK = 1000;
    private static final int SEA = 63;
    /** Probe on b1008b4: side 4 at R=300, PRF 40000, peakPower 10.92, inside (8, 64). */
    private static final int CUBE_A = 4;

    private RadarK1Golden() {}

    public static void main(String[] args) {
        s0();
        System.err.println("S6 cube side " + CUBE_A);
        StringBuilder out = new StringBuilder(1 << 20);
        out.append("{\"meta\":{\"card\":\"K1\",\"baseline\":\"b1008b4\",\"java\":\"")
                .append(esc(System.getProperty("java.version"))).append("\",\"rel\":1e-6,\"abs\":1e-9}");
        out.append(",\"S1\":").append(s1());
        out.append(",\"S2\":").append(s2());
        out.append(",\"S3\":").append(s3());
        out.append(",\"S4\":").append(s4());
        out.append(",\"S5\":").append(s5());
        out.append(",\"S6\":").append(s6());
        out.append(",\"S7\":").append(s7());
        out.append(",\"S8\":").append(s8());
        out.append(",\"S9\":").append(s9());
        out.append('}');
        System.out.print(out);
    }

    private static void s0() {
        boolean work = RadarSeal.WORK == RadarKernelWork.class && PropSeal.WORK == PropagationChannelWork.class;
        boolean dat = RadarK1Golden.class.getResource("/assets/radaraddon/seal/r.dat") == null
                && RadarK1Golden.class.getResource("/assets/radaraddon/seal/p.dat") == null;
        boolean ring = !EchoRingCache.has(7L);
        if (!work || !dat || !ring) {
            System.err.println("S0 fail work=" + work + " dat=" + dat + " ring=" + ring);
            System.exit(2);
        }
        System.err.println("S0 ok");
    }

    private static String s1() {
        List<String> rows = new ArrayList<>();
        String[] names = {"L", "S", "X"};
        for (String name : names) {
            boolean seen = false;
            boolean gone = false;
            int end = "L".equals(name) ? 5500 : 3000;
            for (int r = 100; r <= end; r += 50) {
                RadarQuery q = band(name);
                if ("X".equals(name)) q.prfHz = 1000;
                q.oy = 66;
                RadarSpan span = one(q, bodyAt(r, 66, 20, 40, 10, 10), null, EmClimateSlice.EMPTY);
                String caseName = name + "/R=" + r;
                if ("X".equals(name)) caseName = "X/prf=1000/R=" + r;
                Integer ticks = r == 1000 ? ticks(q, bodyAt(r, 66, 20, 40, 10, 10), null, EmClimateSlice.EMPTY) : null;
                rows.add(spanRow(caseName, span, ticks));
                if (span != null) seen = true;
                else gone = true;
            }
            System.err.println("S1 " + name + " seen=" + seen + " gone=" + gone);
        }
        return list(rows);
    }

    private static String s2() {
        List<String> rows = new ArrayList<>();
        int[] heights = {62, 70, 72, 74, 76, 78, 82, 90, 110, 150};
        String[] bands = {"L", "S", "X"};
        for (String name : bands) {
            RadarQuery q = band(name);
            q.oy = 80;
            q.prfHz = 1000;
            for (int h : heights) {
                SensorHeightGrid wall = wall(480, 520, h);
                SensorSnapshot snap = snap(new SensorBody[0], wall, null, EmClimateSlice.EMPTY);
                float excess = RadarKernel.ridgeExcess(snap, q, 1000, 70, 0);
                float clarity = RadarKernel.ridgeClarity(snap, q, 1000, 70, 0);
                float[] peak = RadarKernel.ridgePeak(snap, q, 1000, 70, 0);
                rows.add(ridgeRow(name + "/H=" + h, excess, clarity, peak));
            }
        }
        RadarQuery x = band("X");
        x.oy = 80;
        x.prfHz = 1000;
        SensorSnapshot thin = snap(new SensorBody[0], wall(496, 504, 110), null, EmClimateSlice.EMPTY);
        rows.add(ridgeRow("X/thin", RadarKernel.ridgeExcess(thin, x, 1000, 70, 0),
                RadarKernel.ridgeClarity(thin, x, 1000, 70, 0), RadarKernel.ridgePeak(thin, x, 1000, 70, 0)));
        SensorSnapshot unknown = snap(new SensorBody[0], wall(480, 520, -1), null, EmClimateSlice.EMPTY);
        rows.add(ridgeRow("X/unknown", RadarKernel.ridgeExcess(unknown, x, 1000, 70, 0),
                RadarKernel.ridgeClarity(unknown, x, 1000, 70, 0), RadarKernel.ridgePeak(unknown, x, 1000, 70, 0)));
        SensorHeightGrid wall90 = wall(480, 520, 90);
        RadarQuery xq = band("X");
        xq.oy = 80;
        xq.prfHz = 1000;
        SensorBody target = bodyAt(1000, 70, 20, 40, 10, 10);
        RadarSpan span = RadarKernel.query(snap(new SensorBody[]{target}, wall90, null, EmClimateSlice.EMPTY), xq).spanOf(7L);
        int ticks = ticks(xq, target, wall90, EmClimateSlice.EMPTY);
        rows.add(spanRow("X/query/H=90", span, ticks));
        return list(rows);
    }

    private static String s3() {
        List<String> rows = new ArrayList<>();
        int[] seas = {0, 2, 6};
        double[] scales = {0.5, 0.75, 1, 1.5, 2, 4};
        for (String name : new String[]{"L", "S", "X"}) {
            for (int sea : seas) {
                EmClimateSlice climate = climate(0, 0, 0, sea, EmClimateSlice.BIOME_UNKNOWN);
                RadarQuery q = band(name);
                q.oy = 100;
                float r1 = RadarKernel.multipathNullRange(q, 17);
                rows.add(obj("case", name + "/sea=" + sea + "/R1", "R1", num(r1), "el", "null", "mp", "null"));
                System.err.println("S3 " + name + " sea=" + sea + " R1=" + r1);
                for (double scale : scales) {
                    placeMp(rows, name + "/sea=" + sea + "/k=" + scale, q, climate, scale * r1, 80);
                }
                placeMp(rows, name + "/sea=" + sea + "/R=20", q, climate, 20, 80);
            }
        }
        RadarQuery edge = band("X");
        edge.oy = 100;
        EmClimateSlice sea2 = climate(0, 0, 0, 2, EmClimateSlice.BIOME_UNKNOWN);
        placeMp(rows, "X/edge/ht=0.5", edge, sea2, 1000, SEA + 0.5);
        RadarQuery low = band("X");
        low.oy = SEA + 3;
        placeMp(rows, "X/edge/hr=3", low, sea2, 1000, 80);
        RadarQuery yard = band("X");
        yard.oy = 100;
        SensorBody far = bodyAt(2.0e6, 80, 0, 40, 10, 10);
        double[] g = geom(yard.ox, yard.oy, far.x, far.y, far.z);
        double mp = RadarKernel.seaMultipath(snap(new SensorBody[0], null, null, sea2), yard, g[0], far.x, far.y, far.z, g[1]);
        rows.add(obj("case", "X/edge/shipyard", "R1", "null", "el", num(g[1]), "mp", num(mp)));
        placeEl(rows, "X/edge/el=20", edge, sea2, 20);
        RadarQuery ht2 = band("X");
        ht2.oy = 100;
        float r1raw = RadarKernel.multipathNullRange(ht2, 2);
        rows.add(obj("case", "X/edge/ht=2/R1", "R1", num(r1raw), "el", "null", "mp", "null"));
        placeMp(rows, "X/edge/ht=2", ht2, sea2, r1raw, SEA + 2);
        SensorHeightGrid land = wall(496, 504, 70);
        RadarQuery mid = band("X");
        mid.oy = 100;
        SensorBody landTarget = bodyAt(1000, 80, 0, 40, 10, 10);
        double[] gl = geom(0, 100, 1000, 80, 0);
        double mpl = RadarKernel.seaMultipath(snap(new SensorBody[0], land, null, sea2), mid, gl[0], 1000, 80, 0, gl[1]);
        rows.add(obj("case", "X/edge/land-mid", "R1", "null", "el", num(gl[1]), "mp", num(mpl)));
        return list(rows);
    }

    private static String s4() {
        List<String> rows = new ArrayList<>();
        String[] bands = {"L", "S", "C", "X", "Ku"};
        int[] ranges = {500, 1000, 2000, 4000, 8000};
        float[] rains = {0.07f, 0.09f, 0.5f, 1f};
        float[] fogs = {0.5f, 1f};
        float[] thunders = {0.39f, 0.41f, 1f};
        for (String name : bands) {
            RadarQuery q = band(name);
            SensorSnapshot clear = snap(new SensorBody[0], null, null, EmClimateSlice.EMPTY);
            for (int r : ranges) {
                rows.add(mul(name + "/clear/R=" + r, PropagationChannel.rainMul(clear, q, r),
                        PropagationChannel.fogMul(clear, q, r), PropagationChannel.lightningThreshMul(clear, q)));
            }
            for (float rain : rains) {
                SensorSnapshot wet = snap(new SensorBody[0], null, null, climate(rain, 0, 0, 2, EmClimateSlice.BIOME_UNKNOWN));
                for (int r : ranges) {
                    rows.add(mul(name + "/rain=" + rain + "/R=" + r, PropagationChannel.rainMul(wet, q, r),
                            PropagationChannel.fogMul(wet, q, r), PropagationChannel.lightningThreshMul(wet, q)));
                }
            }
            for (float fog : fogs) {
                SensorSnapshot foggy = snap(new SensorBody[0], null, null, climate(0, 0, fog, 2, EmClimateSlice.BIOME_UNKNOWN));
                for (int r : ranges) {
                    rows.add(mul(name + "/fog=" + fog + "/R=" + r, PropagationChannel.rainMul(foggy, q, r),
                            PropagationChannel.fogMul(foggy, q, r), PropagationChannel.lightningThreshMul(foggy, q)));
                }
            }
            for (float thunder : thunders) {
                SensorSnapshot storm = snap(new SensorBody[0], null, null, climate(0, thunder, 0, 2, EmClimateSlice.BIOME_UNKNOWN));
                rows.add(mul(name + "/thunder=" + thunder, PropagationChannel.rainMul(storm, q, 1000),
                        PropagationChannel.fogMul(storm, q, 1000), PropagationChannel.lightningThreshMul(storm, q)));
            }
        }
        RadarQuery x = band("X");
        x.oy = 66;
        x.prfHz = 1000;
        SensorBody target = bodyAt(600, 66, 20, 40, 10, 10);
        RadarSpan dry = one(x, target, null, EmClimateSlice.EMPTY);
        rows.add(spanRow("X/query/clear", dry, ticks(x, target, null, EmClimateSlice.EMPTY),
                RadarKernel.query(snap(new SensorBody[]{target}, null, null, EmClimateSlice.EMPTY), x).quality.raining));
        EmClimateSlice pour = climate(1f, 0, 0, 2, EmClimateSlice.BIOME_UNKNOWN);
        RadarSpan wetSpan = one(x, target, null, pour);
        rows.add(spanRow("X/query/rain=1", wetSpan, ticks(x, target, null, pour),
                RadarKernel.query(snap(new SensorBody[]{target}, null, null, pour), x).quality.raining));
        return list(rows);
    }

    private static String s5() {
        List<String> rows = new ArrayList<>();
        String[] names = {"L", "S", "X", "STT"};
        byte[] biomes = {EmClimateSlice.BIOME_UNKNOWN, EmClimateSlice.BIOME_OCEAN, EmClimateSlice.BIOME_COAST, EmClimateSlice.BIOME_FOREST};
        String[] biomeNames = {"UNKNOWN", "OCEAN", "COAST", "FOREST"};
        for (String name : names) {
            RadarQuery q = band(name);
            double vb = q.lambda * q.prfHz / 2.0;
            EmClimateSlice base = EmClimateSlice.EMPTY;
            double width = 0.55 + 0.40 * base.seaState + 0.15 * clamp(q.minSpeedGate, 0.4, 4);
            double[] speeds = speeds(vb, width);
            for (double speed : speeds) {
                for (int b = 0; b < biomes.length; b++) {
                    EmClimateSlice climate = climate(0, 0, 0, 2, biomes[b]);
                    SensorSnapshot snap = snap(new SensorBody[0], null, null, climate);
                    for (boolean down : new boolean[]{false, true}) {
                        double m = PropagationChannel.mtiMul(snap, q, speed, 0, 0, 1200, 0, 0, down);
                        rows.add(obj("case", name + "/v=" + speed + "/" + biomeNames[b] + "/down=" + down, "mti", num(m)));
                    }
                }
            }
            System.err.println("S5 " + name + " vb=" + vb);
        }
        RadarQuery l = band("L");
        l.oy = 66;
        double vb = l.lambda * l.prfHz / 2.0;
        SensorBody blind = bodyAt(1200, 66, vb, 40, 10, 10);
        SensorBody away = bodyAt(1200, 66, 20, 40, 10, 10);
        rows.add(spanRow("L/query/v=vb", one(l, blind, null, EmClimateSlice.EMPTY),
                ticks(l, blind, null, EmClimateSlice.EMPTY)));
        rows.add(spanRow("L/query/v=20", one(l, away, null, EmClimateSlice.EMPTY),
                ticks(l, away, null, EmClimateSlice.EMPTY)));
        return list(rows);
    }

    private static String s6() {
        List<String> rows = new ArrayList<>();
        double[] prfs = {0.5, 1, 350, 800, 2500, 8000, 10000, 12000, 37000, 38000};
        for (double prf : prfs) {
            rows.add(obj("case", "prf=" + prf, "rUnamb", num(RadarKernel.unambRange(prf))));
        }
        int[] ranges = {300, 370, 380, 386, 500, 745, 755, 760, 1200};
        for (int r : ranges) {
            for (double prf : new double[]{8000, 40000}) {
                RadarQuery q = band("X");
                q.oy = 66;
                q.prfHz = prf;
                SensorBody body = bodyAt(r, 66, 20, CUBE_A, CUBE_A, CUBE_A);
                RadarSpan span = one(q, body, null, EmClimateSlice.EMPTY);
                rows.add(spanRow("X/a=" + CUBE_A + "/R=" + r + "/prf=" + (int) prf, span,
                        ticks(q, body, null, EmClimateSlice.EMPTY)));
            }
        }
        return list(rows);
    }

    private static String s7() {
        List<String> rows = new ArrayList<>();
        int half = 1000;
        int side = half * 2 + 1;
        int n = side * side;
        float[] near = new float[n];
        for (int iz = 0; iz < side; iz++) {
            int z0 = (iz - half) * 8;
            for (int ix = 0; ix < side; ix++) {
                int x0 = (ix - half) * 8;
                near[iz * side + ix] = (float) cellNear(x0, z0);
            }
        }
        short[] h = new short[n];
        int[] r0s = r0s();
        String[] configs = {"C1", "C2", "C3", "C4", "C5", "C6"};
        for (String cfg : configs) {
            int[] far = new int[48];
            for (int r0 : r0s) {
                for (int i = 0; i < n; i++) h[i] = (short) ((near[i] >= r0 ? 200 : 62) + 1);
                RadarQuery q = clutterQuery(cfg);
                RadarFrame frame = RadarKernel.query(snap(new SensorBody[0], new SensorHeightGrid(0, 0, half, SEA, h), null, EmClimateSlice.EMPTY), q);
                boolean[] hit = new boolean[48];
                for (ClutterSample sample : frame.clutter) hit[sample.az()] = true;
                StringBuilder bits = new StringBuilder(48);
                for (int a = 0; a < 48; a++) {
                    bits.append(hit[a] ? '#' : '.');
                    if (hit[a]) far[a] = r0;
                }
                rows.add(obj("case", cfg + "/r0=" + r0, "bitmap", bits.toString(),
                        "raysUsed", Integer.toString(frame.quality.raysUsed),
                        "budgetExhausted", frame.quality.budgetExhausted ? "true" : "false"));
            }
            StringBuilder farJson = new StringBuilder("[");
            for (int a = 0; a < 48; a++) {
                if (a > 0) farJson.append(',');
                farJson.append(far[a]);
            }
            farJson.append(']');
            rows.add(obj("case", cfg + "/far", "far", farJson.toString()));
            if ("C2".equals(cfg)) {
                System.err.println("S7 C2 far0=" + far[0] + " far40=" + far[40]);
            }
        }
        byte[] biomes = {
                EmClimateSlice.BIOME_UNKNOWN, EmClimateSlice.BIOME_OCEAN, EmClimateSlice.BIOME_COAST,
                EmClimateSlice.BIOME_FOREST, EmClimateSlice.BIOME_DESERT, EmClimateSlice.BIOME_SNOW,
                EmClimateSlice.BIOME_MOUNTAIN, EmClimateSlice.BIOME_SWAMP
        };
        String[] biomeNames = {"UNKNOWN", "OCEAN", "COAST", "FOREST", "DESERT", "SNOW", "MOUNTAIN", "SWAMP"};
        for (int b = 0; b < biomes.length; b++) {
            for (boolean down : new boolean[]{false, true}) {
                for (float rain : new float[]{0f, 1f}) {
                    for (String name : new String[]{"L", "X"}) {
                        RadarQuery q = band(name);
                        EmClimateSlice climate = climate(rain, 0, 0, 2, biomes[b]);
                        SensorSnapshot snap = snap(new SensorBody[0], null, null, climate);
                        for (double el : new double[]{-3, 0.5}) {
                            float p = PropagationChannel.clutterPower(snap, q, 200, el, down);
                            rows.add(obj("case", "pwr/" + biomeNames[b] + "/down=" + down + "/rain=" + rain + "/" + name + "/el=" + el,
                                    "clutter", num(p)));
                        }
                    }
                }
            }
        }
        return list(rows);
    }

    private static String s8() {
        List<String> rows = new ArrayList<>();
        double[][] places = {{0, 66, 0}, {300, 66, 0}, {600, 66, 0}, {1999, 66, 0}, {2001, 66, 0}, {600, 66, 500}};
        String[] placeNames = {"radar", "mid", "target", "r=1999", "r=2001", "side"};
        for (int i = 0; i < places.length; i++) {
            for (double power : new double[]{1, 10}) {
                RadarQuery q = band("X");
                q.oy = 66;
                q.prfHz = 1000;
                SensorJamSource jam = new SensorJamSource(9, places[i][0], places[i][1], places[i][2], power, 2000);
                SensorBody target = bodyAt(600, 66, 20, 40, 10, 10);
                SensorSnapshot snap = new SensorSnapshot(0, 1, 1, 1, TICK, SEED, SEA,
                        new SensorBody[]{target}, null, new SensorJamSource[]{jam}, SeenTerrainSlice.EMPTY, EmClimateSlice.EMPTY);
                RadarSpan span = RadarKernel.query(snap, q).spanOf(7L);
                rows.add(spanRow(placeNames[i] + "/p=" + (int) power, span, ticksJam(q, target, jam)));
            }
        }
        return list(rows);
    }

    private static String s9() {
        List<String> rows = new ArrayList<>();
        long ship = 42L;
        EchoRing ring = new EchoRing();
        ring.complete = true;
        ring.radar = true;
        for (int az = 0; az < EchoRing.AZ; az++) {
            ring.az[2 * EchoRing.AZ + az] = 0.2f + az * 0.01f;
            ring.az[3 * EchoRing.AZ + az] = 1.5f + az * 0.02f;
        }
        for (int band = 0; band < EchoRing.BANDS; band++) ring.plan[band] = 3f + band;
        EchoRingCache.put(ship, ring);
        float bowX = 1f, bowZ = 0f, upX = 0f, upY = 1f, upZ = 0f;
        double[][] look = {
                {100, 0, 0}, {-100, 0, 0}, {0, 0, 100}, {0, 0, -100},
                {100, 0, 100}, {100, 0, -100}, {0, 100, 0}, {0, -100, 0}
        };
        String[] lookNames = {"bow", "stern", "port", "starboard", "bow-port", "bow-starboard", "up", "down"};
        for (int i = 0; i < look.length; i++) {
            float sigma = EchoRingCache.sigma(ship, 0, 0, 0, look[i][0], look[i][1], look[i][2], bowX, bowZ, upX, upY, upZ, 0.03);
            rows.add(obj("case", "sigma/" + lookNames[i], "sigma", num(sigma)));
        }
        float edge = EchoRingCache.sigma(ship, 0, 0, 0, 100, 0, 0, bowX, bowZ, upX, upY, upZ, 0.299792 / 8.2);
        rows.add(obj("case", "sigma/ghz=8.2", "sigma", num(edge)));
        EchoVolume vol = new EchoVolume(ship, 0, 64, 0, 4, 4, 4, 4);
        vol.complete = true;
        Arrays.fill(vol.cells, (byte) 2);
        for (int index : new int[]{0, 10, 100, 180}) {
            rows.add(obj("case", "echo/" + index, "echo", num(RadarKernel.sampleEcho(vol, index))));
        }
        EchoRingCache.clear(ship);
        boolean empty = !EchoRingCache.has(ship) && !EchoRingCache.has(7L);
        System.err.println(empty ? "S9 cache empty" : "S9 cache dirty");
        if (!empty) System.exit(3);
        return list(rows);
    }

    private static RadarQuery clutterQuery(String cfg) {
        RadarQuery q = band("X");
        q.oy = 80;
        q.pitchDeg = 0;
        q.ox = 0;
        q.oz = 0;
        q.halfAzDeg = 180;
        q.elPattern = RadarQuery.EL_PENCIL;
        q.dwellPaint = false;
        q.rayBudget = 48;
        q.headingDeg = 0;
        q.prevHeadingDeg = Double.NaN;
        switch (cfg) {
            case "C1" -> { q.elPattern = RadarQuery.EL_PENCIL; q.dwellPaint = false; q.rayBudget = 48; }
            case "C2" -> { q.elPattern = RadarQuery.EL_PENCIL; q.dwellPaint = true; q.rayBudget = 48; }
            case "C3" -> { q.elPattern = RadarQuery.EL_FAN; q.halfElDeg = 42; q.elBelowDeg = 5; q.dwellPaint = false; }
            case "C4" -> { q.elPattern = RadarQuery.EL_FAN; q.halfElDeg = 42; q.elBelowDeg = 5; q.halfAzDeg = 40; }
            case "C5" -> { q.elPattern = RadarQuery.EL_PENCIL; q.rayBudget = 24; }
            case "C6" -> {
                q.elPattern = RadarQuery.EL_FAN;
                q.halfElDeg = 42;
                q.elBelowDeg = 5;
                q.dwellPaint = true;
                q.halfAzDeg = 6;
                q.headingDeg = 90;
                q.prevHeadingDeg = Double.NaN;
            }
            default -> { }
        }
        return q;
    }

    private static int[] r0s() {
        int n = ((1040 - 16) / 8) + 1 + 4;
        int[] r = new int[n];
        int i = 0;
        for (int v = 16; v <= 1040; v += 8) r[i++] = v;
        r[i++] = 1500;
        r[i++] = 3000;
        r[i++] = 6000;
        r[i] = 7900;
        return r;
    }

    private static void placeMp(List<String> rows, String name, RadarQuery q, EmClimateSlice climate, double wantR, double ty) {
        double dy = ty - q.oy;
        double rh = wantR <= Math.abs(dy) ? 0 : Math.sqrt(wantR * wantR - dy * dy);
        double[] g = geom(q.ox, q.oy, q.ox + rh, ty, q.oz);
        double mp = RadarKernel.seaMultipath(snap(new SensorBody[0], null, null, climate), q, g[0], q.ox + rh, ty, q.oz, g[1]);
        rows.add(obj("case", name, "R1", "null", "el", num(g[1]), "mp", num(mp)));
    }

    private static void placeEl(List<String> rows, String name, RadarQuery q, EmClimateSlice climate, double elDeg) {
        double rh = 1000;
        double ty = q.oy + rh * Math.tan(Math.toRadians(elDeg));
        double[] g = geom(q.ox, q.oy, q.ox + rh, ty, q.oz);
        double mp = RadarKernel.seaMultipath(snap(new SensorBody[0], null, null, climate), q, g[0], q.ox + rh, ty, q.oz, g[1]);
        rows.add(obj("case", name, "R1", "null", "el", num(g[1]), "mp", num(mp)));
    }

    private static double[] geom(double ox, double oy, double tx, double ty, double tz) {
        double dx = tx - ox, dy = ty - oy, dz = tz - 0;
        double r = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double el = SensorMath.elDeg(dx, dy, dz);
        return new double[]{r, el};
    }

    private static double[] speeds(double vb, double width) {
        double[] edge = {0.97, 1.03, 0.955, 1.045, 0.945, 1.055};
        double[] out = new double[4 + edge.length * 3 + 1];
        int i = 0;
        out[i++] = 0;
        out[i++] = 0.5 * width;
        out[i++] = width * 0.99;
        out[i++] = width * 1.01;
        for (int n = 1; n <= 3; n++) {
            for (double f : edge) out[i++] = n * vb * f;
        }
        out[i] = 0.5 * vb;
        return out;
    }

    private static RadarQuery band(String name) {
        RadarQuery q = new RadarQuery();
        q.ox = 0;
        q.oy = 66;
        q.oz = 0;
        q.headingDeg = 0;
        q.halfAzDeg = 40;
        q.seaLevel = SEA;
        q.worldTick = TICK;
        q.worldSeed = SEED;
        q.ownId = 1;
        q.mode = RadarQueryMode.RWS;
        q.peakPower = 0.35;
        q.gain = 18;
        q.pitchDeg = 0;
        switch (name) {
            case "L" -> { q.lambda = 0.30; q.prfHz = 350; }
            case "S" -> { q.lambda = 0.10; q.prfHz = 800; }
            case "C" -> { q.lambda = 0.05; q.prfHz = 2500; }
            case "Ku" -> { q.lambda = 0.02; q.prfHz = 10000; }
            case "STT" -> { q.lambda = 0.03; q.prfHz = 12000; q.mode = RadarQueryMode.STT; q.focusId = 7; }
            default -> { q.lambda = 0.03; q.prfHz = 8000; }
        }
        return q;
    }

    private static SensorBody bodyAt(double x, double y, double vx, double dx, double dy, double dz) {
        return new SensorBody(7, x, y, 0, vx, 0, 0, dx, dy, dz, TICK, null, false, false, false, "ship");
    }

    private static SensorSnapshot snap(SensorBody[] bodies, SensorHeightGrid terrain, SensorJamSource[] jams, EmClimateSlice climate) {
        return new SensorSnapshot(0, 1, 1, 1, TICK, SEED, SEA, bodies, terrain, jams, SeenTerrainSlice.EMPTY, climate);
    }

    private static EmClimateSlice climate(float rain, float thunder, float fog, int sea, byte biome) {
        return new EmClimateSlice(rain, thunder, fog, 0.55f, sea, 1.333f, EmClimateSlice.DUCT_NONE,
                0, 0, 0, biome, 0, 0, 0, 0);
    }

    private static RadarSpan one(RadarQuery q, SensorBody body, SensorHeightGrid terrain, EmClimateSlice climate) {
        return RadarKernel.query(snap(new SensorBody[]{body}, terrain, null, climate), q).spanOf(7L);
    }

    private static int ticks(RadarQuery q, SensorBody body, SensorHeightGrid terrain, EmClimateSlice climate) {
        int n = 0;
        for (int t = 1000; t < 2000; t++) {
            SensorBody moved = new SensorBody(body.id, body.x, body.y, body.z, body.vx, body.vy, body.vz,
                    body.dx, body.dy, body.dz, t, null, false, false, false, body.type);
            RadarQuery copy = q.copy();
            copy.worldTick = t;
            RadarSpan span = RadarKernel.query(snap(new SensorBody[]{moved}, terrain, null, climate), copy).spanOf(7L);
            if (span != null && span.pdPass) n++;
        }
        return n;
    }

    private static int ticksJam(RadarQuery q, SensorBody body, SensorJamSource jam) {
        int n = 0;
        for (int t = 1000; t < 2000; t++) {
            SensorBody moved = new SensorBody(body.id, body.x, body.y, body.z, body.vx, body.vy, body.vz,
                    body.dx, body.dy, body.dz, t, null, false, false, false, body.type);
            RadarQuery copy = q.copy();
            copy.worldTick = t;
            SensorSnapshot shot = new SensorSnapshot(0, 1, 1, 1, t, SEED, SEA, new SensorBody[]{moved}, null,
                    new SensorJamSource[]{jam}, SeenTerrainSlice.EMPTY, EmClimateSlice.EMPTY);
            RadarSpan span = RadarKernel.query(shot, copy).spanOf(7L);
            if (span != null && span.pdPass) n++;
        }
        return n;
    }

    private static SensorHeightGrid wall(int x0, int x1, int height) {
        int half = 140;
        int side = half * 2 + 1;
        short[] h = new short[side * side];
        for (int iz = 0; iz < side; iz++) {
            for (int ix = 0; ix < side; ix++) {
                int wx = (ix - half) * 8;
                if (wx + 8 <= x0 || wx >= x1) continue;
                if (height < 0) continue;
                h[iz * side + ix] = (short) (height + 1);
            }
        }
        return new SensorHeightGrid(0, 0, half, SEA, h);
    }

    private static double cellNear(int x0, int z0) {
        double x = x0 <= 0 && x0 + 8 > 0 ? 0 : (x0 > 0 ? x0 : x0 + 8);
        double z = z0 <= 0 && z0 + 8 > 0 ? 0 : (z0 > 0 ? z0 : z0 + 8);
        return Math.hypot(x, z);
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static String spanRow(String name, RadarSpan span, Integer ticks) {
        return spanRow(name, span, ticks, null);
    }

    private static String spanRow(String name, RadarSpan span, Integer ticks, Boolean raining) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"case\":").append(quote(name));
        sb.append(",\"present\":").append(span != null);
        if (span == null) {
            sb.append(",\"snr\":null,\"snr01\":null,\"pd\":null,\"pass\":false,\"minRange\":null,\"maxRange\":null,\"masked\":false");
        } else {
            sb.append(",\"snr\":").append(num(span.peakPower));
            sb.append(",\"snr01\":").append(num(span.snr));
            sb.append(",\"pd\":").append(num(span.pd));
            sb.append(",\"pass\":").append(span.pdPass);
            sb.append(",\"minRange\":").append(num(span.minRange));
            sb.append(",\"maxRange\":").append(num(span.maxRange));
            sb.append(",\"masked\":").append(span.clutterMasked);
        }
        if (ticks != null) sb.append(",\"passCount1000\":").append(ticks);
        if (raining != null) sb.append(",\"raining\":").append(raining);
        sb.append('}');
        return sb.toString();
    }

    private static String ridgeRow(String name, float excess, float clarity, float[] peak) {
        return obj("case", name, "excess", num(excess), "clarity", num(clarity),
                "peak0", peak == null ? "null" : num(peak[0]),
                "peak1", peak == null ? "null" : num(peak[1]),
                "peak2", peak == null ? "null" : num(peak[2]),
                "peak3", peak == null ? "null" : num(peak[3]),
                "detect", clarity >= RadarKernel.DETECT_MIN ? "true" : "false",
                "lock", clarity >= RadarKernel.LOCK_MIN ? "true" : "false");
    }

    private static String mul(String name, double rain, double fog, double lightning) {
        return obj("case", name, "rain", num(rain), "fog", num(fog), "lightning", num(lightning));
    }

    private static String obj(String... kv) {
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        for (int i = 0; i < kv.length; i += 2) {
            if (i > 0) sb.append(',');
            sb.append(quote(kv[i])).append(':');
            String v = kv[i + 1];
            if ("case".equals(kv[i]) || "bitmap".equals(kv[i])) sb.append(quote(v));
            else sb.append(v);
        }
        sb.append('}');
        return sb.toString();
    }

    private static String list(List<String> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append('[');
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(rows.get(i));
        }
        sb.append(']');
        return sb.toString();
    }

    private static String num(float v) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return "null";
        return Double.toString((double) v);
    }

    private static String num(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "null";
        return Double.toString(v);
    }

    private static String quote(String v) {
        return "\"" + esc(v) + "\"";
    }

    private static String esc(String v) {
        return v.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
