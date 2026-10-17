package com.yourname.radaraddon.flight;

/**
 * 飞行内核入口。游戏 tick 发布样本；{@code radaraddon-flight} 只做中段积分。
 * {@code -Dradaraddon.flightCore=false} 时制导退回 {@code MissileSteering}。
 */
public final class FlightCore {

    public static final String PROP = "radaraddon.flightCore";
    private static final FlightBank BANK = new FlightBank();
    private static final Thread WORKER;
    private static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty(PROP, "true"));

    static {
        Thread t = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    long t0 = System.nanoTime();
                    int n = BANK.drain();
                    // #region agent log
                    com.yourname.radaraddon.debug.TickOccupancyProbe.noteFlight(
                            System.nanoTime() - t0, n, Thread.currentThread().getState().name());
                    // #endregion
                    Thread.sleep(15L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Throwable ignored) {
                }
            }
        }, "radaraddon-flight");
        t.setDaemon(true);
        t.start();
        WORKER = t;
    }

    private FlightCore() {}

    public static boolean enabled() {
        return enabled;
    }

    public static void setEnabled(boolean on) {
        enabled = on;
    }

    public static FlightBank bank() {
        return BANK;
    }

    public static void offer(FlightSample sample) {
        BANK.offer(sample);
    }

    public static FlightWrite integrateNow(FlightSample sample) {
        return FlightKernel.integrate(sample, 1);
    }

    public static Thread worker() {
        return WORKER;
    }
}
