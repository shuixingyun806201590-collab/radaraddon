package com.yourname.radaraddon.debug;

import java.lang.management.ManagementFactory;

/** Caller-thread only. Never enable a VM option or enumerate threads to measure a phase. */
public final class AllocationMeter {
    private static final com.sun.management.ThreadMXBean BEAN=lookup();
    private static volatile boolean unavailable;
    private AllocationMeter() {}

    private static com.sun.management.ThreadMXBean lookup() {
        try {
            if (ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean b
                    && b.isThreadAllocatedMemorySupported() && b.isThreadAllocatedMemoryEnabled()) return b;
        } catch (RuntimeException | LinkageError unsupported) { /* optional counter */ }
        return null;
    }

    public static boolean available() { return BEAN!=null && !unavailable; }
    public static long start() {
        if (!AirCombatProbe.enabled() || !available()) return -1;
        try {
            long value=BEAN.getCurrentThreadAllocatedBytes();
            if (value>=0) AirCombatProbe.measured();
            return value;
        }
        catch (RuntimeException | LinkageError unsupported) { unavailable=true; return -1; }
    }
    public static long delta(long start) {
        return start<0 ? 0 : Math.max(0,start()-start);
    }
}
