package com.yourname.radaraddon.sensor;

/**
 * MIT sensor core entry. Zero Minecraft types.
 * Feature flag: {@code -Dradaraddon.sensorCore=false} disables kernel observations.
 * Legacy receivers may use their own fallback; unified airborne receivers retain bounded memory only.
 * This package can be split into a standalone jar later (P3); it is not vendored SimLib.
 */
public final class SensorCore {
    private static final SensorWorldBank BANK = new SensorWorldBank();
    private static final Thread WORKER;
    private static volatile boolean enabled = !"false".equalsIgnoreCase(
            System.getProperty("radaraddon.sensorCore", "true"));
    /** Default off: IFF stays a BE post-process so friends still paint omni. */
    private static volatile boolean iffInSnapshot = "true".equalsIgnoreCase(
            System.getProperty("radaraddon.sensorIff", "false"));

    static {
        Thread t = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    long t0 = System.nanoTime();
                    int n = BANK.drain();
                    // #region agent log
                    com.yourname.radaraddon.debug.TickOccupancyProbe.noteSensor(
                            System.nanoTime() - t0, n, Thread.currentThread().getState().name());
                    // #endregion
                    Thread.sleep(15L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Throwable ignored) {
                }
            }
        }, "radaraddon-sensor");
        t.setDaemon(true);
        t.start();
        WORKER = t;
    }

    private SensorCore() {}

    public static boolean enabled() {
        return enabled;
    }

    public static void setEnabled(boolean on) {
        enabled = on;
    }

    public static boolean iffInSnapshot() {
        return iffInSnapshot;
    }

    public static void setIffInSnapshot(boolean on) {
        iffInSnapshot = on;
    }

    public static SensorWorldBank bank() {
        return BANK;
    }

    public static void publish(SensorSnapshot snap) {
        BANK.offer(snap);
    }

    public static SensorSnapshot snapshot(long dimKey) {
        return BANK.snapshot(dimKey);
    }

    public static RadarFrame query(RadarQuery q) {
        if (!enabled || q == null) return RadarFrame.empty();
        SensorSnapshot snap = BANK.snapshot(q.dimKey);
        return RadarKernel.query(snap, q);
    }

    public static Thread worker() {
        return WORKER;
    }
}
