package com.yourname.radaraddon.debug;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Debug-only occupancy probe. Writes one NDJSON line every 40 server ticks.
 * Top-level on purpose: ServerEvents / tick classes must not reference inner types.
 */
public final class TickOccupancyProbe {
    private static final Path LOG = Path.of("D:/5/debug-a1aecd.log");
    private static final String SID = "a1aecd";

    private static long lvlNs;
    private static long reflectNs;
    private static long idxNs;
    private static long trailNs;
    private static long echoNs;
    private static long vsNs;
    private static long chaseNs;
    private static long otherLvlNs;
    private static long srvNs;
    private static long fanNs;
    private static long trackNs;
    private static long mgsNs;
    private static long dsNs;
    private static long munNs;
    private static long flightDrainNs;
    private static long sensorDrainNs;
    private static int flightDrainN;
    private static int sensorDrainN;
    private static int flightQ;
    private static int sensorQ;
    private static int dims;
    private static int ships;
    private static int tracked;
    private static int ticks;
    private static String flightState = "";
    private static String sensorState = "";

    private TickOccupancyProbe() {}

    public static synchronized void addReflect(long ns) { reflectNs += ns; }
    public static synchronized void addIdx(long ns) { idxNs += ns; }
    public static synchronized void addTrail(long ns) { trailNs += ns; }
    public static synchronized void addEcho(long ns) { echoNs += ns; }
    public static synchronized void addVs(long ns) { vsNs += ns; }
    public static synchronized void addChase(long ns) { chaseNs += ns; }
    public static synchronized void addOtherLvl(long ns) { otherLvlNs += ns; }
    public static synchronized void addLvl(long ns) { lvlNs += ns; dims++; }
    public static synchronized void addSrv(long ns) { srvNs += ns; }
    public static synchronized void addFan(long ns) { fanNs += ns; }
    public static synchronized void addTrack(long ns) { trackNs += ns; }
    public static synchronized void addMgs(long ns) { mgsNs += ns; }
    public static synchronized void addDs(long ns) { dsNs += ns; }
    public static synchronized void addMun(long ns) { munNs += ns; }
    public static synchronized void noteShips(int n) { if (n > ships) ships = n; }
    public static synchronized void noteTracked(int n) { tracked = n; }

    public static synchronized void noteFlight(long ns, int q, String state) {
        flightDrainNs += ns;
        flightDrainN++;
        flightQ = q;
        if (state != null) flightState = state;
    }

    public static synchronized void noteSensor(long ns, int q, String state) {
        sensorDrainNs += ns;
        sensorDrainN++;
        sensorQ = q;
        if (state != null) sensorState = state;
    }

    public static synchronized void tickEnd() {
        if (!DebugProbe.ON) return;
        ticks++;
        if (ticks < 40) return;
        flush();
    }

    private static synchronized void flush() {
        long now = System.currentTimeMillis();
        String json = "{\"sessionId\":\"" + SID + "\",\"runId\":\"post-fix\",\"hypothesisId\":\"H8-trail\""
                + ",\"location\":\"TickOccupancyProbe.flush\",\"message\":\"tick occupancy\""
                + ",\"timestamp\":" + now + ",\"data\":{"
                + "\"lvlUs\":" + (lvlNs / 1000L)
                + ",\"reflectUs\":" + (reflectNs / 1000L)
                + ",\"idxUs\":" + (idxNs / 1000L)
                + ",\"trailUs\":" + (trailNs / 1000L)
                + ",\"echoUs\":" + (echoNs / 1000L)
                + ",\"vsUs\":" + (vsNs / 1000L)
                + ",\"chaseUs\":" + (chaseNs / 1000L)
                + ",\"otherLvlUs\":" + (otherLvlNs / 1000L)
                + ",\"srvUs\":" + (srvNs / 1000L)
                + ",\"fanUs\":" + (fanNs / 1000L)
                + ",\"trackUs\":" + (trackNs / 1000L)
                + ",\"mgsUs\":" + (mgsNs / 1000L)
                + ",\"dsUs\":" + (dsNs / 1000L)
                + ",\"munUs\":" + (munNs / 1000L)
                + ",\"flightDrainUs\":" + (flightDrainNs / 1000L)
                + ",\"sensorDrainUs\":" + (sensorDrainNs / 1000L)
                + ",\"flightN\":" + flightDrainN
                + ",\"sensorN\":" + sensorDrainN
                + ",\"flightQ\":" + flightQ
                + ",\"sensorQ\":" + sensorQ
                + ",\"dims\":" + dims
                + ",\"ships\":" + ships
                + ",\"tracked\":" + tracked
                + ",\"ticks\":" + ticks
                + ",\"flightState\":\"" + flightState + "\""
                + ",\"sensorState\":\"" + sensorState + "\""
                + "}}";
        // #region agent log
        try {
            Files.writeString(LOG, json + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
        // #endregion
        lvlNs = reflectNs = idxNs = trailNs = echoNs = vsNs = chaseNs = otherLvlNs = 0L;
        srvNs = fanNs = trackNs = mgsNs = dsNs = munNs = 0L;
        flightDrainNs = sensorDrainNs = 0L;
        flightDrainN = sensorDrainN = flightQ = sensorQ = 0;
        dims = ships = tracked = ticks = 0;
        flightState = "";
        sensorState = "";
    }
}
