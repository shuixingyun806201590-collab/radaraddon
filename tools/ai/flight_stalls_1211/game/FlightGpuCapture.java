package flightperf;

import java.lang.reflect.Method;

/** Diagnostic only: existing nonblocking GL timestamps, with an explicit optional launcher A/B. */
final class FlightGpuCapture {
    private static final boolean ENABLED = "1".equals(System.getenv("FLIGHT_GPU_TIMINGS"));
    private static boolean started, stopped;

    static void frame() throws Exception {
        if (!ENABLED || started || FlightPerfProbe.done || FlightPerfProbe.flight < 300) return;
        Class<?> probe = Class.forName("com.yourname.radaraddon.client.perf.GpuProbe");
        Method start = probe.getDeclaredMethod("start", int.class, int.class);
        start.setAccessible(true);
        int mask = Integer.parseInt(System.getenv().getOrDefault("FLIGHT_GPU_AB_MASK", "0"));
        if (mask != 0 && mask != 1) throw new IllegalArgumentException("Only timings or launcher A/B supported");
        if (!Boolean.TRUE.equals(start.invoke(null, 600, mask))) throw new IllegalStateException("GPU timestamp capture unavailable");
        started = true;
        FlightPerfProbe.log("GPU_TIMINGS_BEGIN flight=" + FlightPerfProbe.flight + " mask=" + mask);
    }

    static void finish() throws Exception {
        if (!started || stopped) return;
        stopped = true;
        Method stop = Class.forName("com.yourname.radaraddon.client.perf.GpuProbe").getDeclaredMethod("stop");
        stop.setAccessible(true);
        stop.invoke(null);
        FlightPerfProbe.log("GPU_TIMINGS_END flight=" + FlightPerfProbe.flight);
    }
}
