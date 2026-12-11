package com.yourname.radaraddon.debug;

import java.util.concurrent.atomic.AtomicLongArray;

/** Opt-in counters on the frame trace clock. No files, stack walks or allocations on the hot path. */
public final class CombatPerfProbe {
    public static final int SERVER_BURST_NS=0, SERVER_BURST_CALLS=1, SAM_EVENTS=2,
            CLIENT_FX_NS=3, CLIENT_FX_CALLS=4, STORES_NS=5, ICON_NS=6, SHOCK_NS=7, PAC_EVENTS=8, PAC_SELF_DESTRUCTS=9, WIDTH=10;
    public static final String CSV="combat_server_burst_ns,combat_server_burst_calls,combat_sam_events,combat_client_fx_ns,combat_client_fx_calls,combat_stores_ns,combat_icon_ns,combat_shock_ns,combat_pac_events,combat_pac_self_destructs";
    private static final AtomicLongArray VALUES=new AtomicLongArray(WIDTH);
    private static volatile boolean enabled;
    private CombatPerfProbe() {}
    public static void enable(boolean value) {
        enabled=false;
        for(int i=0;i<WIDTH;i++) VALUES.set(i,0L);
        enabled=value;
    }
    public static long start() { return enabled ? System.nanoTime() : 0L; }
    public static void end(int metric,long start) {
        if(start!=0L && enabled) VALUES.addAndGet(metric,System.nanoTime()-start);
    }
    public static void count(int metric) { if(enabled) VALUES.incrementAndGet(metric); }
    public static void drain(long[] row,int offset) {
        for(int i=0;i<WIDTH;i++) row[offset+i]=VALUES.getAndSet(i,0L);
    }
}
