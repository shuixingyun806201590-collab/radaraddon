package com.yourname.radaraddon.rcws;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * GP-1 卡顿计时：每发服务端耗时、开炮后客户端帧时间。每个键最多 10 秒打一行 {@code [RcwsPerf]}，
 * 只在有样本时打；不改任何行为。没有 Minecraft 类型，能单测。顶层类。
 */
public final class RcwsPerf {

    public static final long WINDOW_NANOS = 10_000_000_000L;
    private static final Map<String, Window> WINDOWS = new LinkedHashMap<>();

    private RcwsPerf() {}

    private static final class Window {
        long start = Long.MIN_VALUE;
        long count;
        long sum;
        long max;
    }

    /** 记一个样本；窗口满 10 秒时把汇总交给 sink（null 不打）。返回打出的那行，没打返回 null。 */
    public static synchronized String sample(String key, long nanos, long nowNanos, Consumer<String> sink) {
        if (key == null || nanos < 0L) return null;
        Window w = WINDOWS.computeIfAbsent(key, k -> new Window());
        if (w.start == Long.MIN_VALUE) w.start = nowNanos;
        w.count++;
        w.sum += nanos;
        if (nanos > w.max) w.max = nanos;
        if (nowNanos - w.start < WINDOW_NANOS) return null;
        String line = String.format(java.util.Locale.ROOT, "[RcwsPerf] %s n=%d avg=%.3fms max=%.3fms",
                key, w.count, w.sum / (double) w.count / 1.0E6, w.max / 1.0E6);
        w.start = nowNanos;
        w.count = 0L;
        w.sum = 0L;
        w.max = 0L;
        if (sink != null) sink.accept(line);
        return line;
    }

    public static synchronized void clear() {
        WINDOWS.clear();
    }
}
