package flightperf;

import java.lang.reflect.Method;

/** Diagnostic only: existing nonblocking GL timestamp probe, without disabling any visual feature. */
final class FlightGpuCapture {
    private static final boolean ENABLED = "1".equals(System.getenv("FLIGHT_GPU_TIMINGS"));
    private static boolean started, stopped;

    static void frame() throws Exception {
        if (!ENABLED || started || FlightPerfProbe.done || FlightPerfProbe.flight < 300) return;
        Class<?> probe = Class.forName("com.yourname.radaraddon.client.perf.GpuProbe");
        Method start = probe.getDeclaredMethod("start", int.class, int.class);
        start.setAccessible(true);
        if (!Boolean.TRUE.equals(start.invoke(null, 600, 0))) throw new IllegalStateException("GPU timestamp capture unavailable");
        started = true;
        FlightPerfProbe.log("GPU_TIMINGS_BEGIN flight=" + FlightPerfProbe.flight + " mask=0 features unchanged");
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
