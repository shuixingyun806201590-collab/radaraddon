package com.yourname.radaraddon.testflight.craft;

import java.util.concurrent.ConcurrentHashMap;

/** Called reflectively by optional CC mixins. No classloading dependency from CC into gameplay classes. */
public final class CraftHooks {
    static final ConcurrentHashMap<Object,CraftLease> BUSES = new ConcurrentHashMap<>();
    static final ConcurrentHashMap<Object,CraftLease> COMPUTERS = new ConcurrentHashMap<>();
    private CraftHooks() {}
    private static final boolean ORIGINAL = Boolean.getBoolean("radaraddon.disableFlightLuaQueue");
    public static java.util.concurrent.Future<Void> submit(Object component, java.util.concurrent.ExecutorService pool,
                                                           java.util.concurrent.Callable<Void> job) {
        CraftLease lease = COMPUTERS.get(component);
        if (ORIGINAL || lease == null || !Thread.currentThread().getName().startsWith("Physics thread"))
            return pool.submit(job);
        return FlightLuaTask.submit(pool, job, lease.queuedLua);
    }
    public static double input(Object component, String port) {
        CraftLease s=COMPUTERS.get(component);
        if(s==null) return Double.NaN;
        // Do not advance the author's internal throttle/shift state while our command owns input.
        return switch(port) {
            case "10_jet_up", "11_jet_dn", "12_right1", "13_left1", "23_down", "24_up", "14_Shirobana" -> 0;
            default -> Double.NaN;
        };
    }
    public static double read(Object bus, String device, String port) {
        CraftLease s=BUSES.get(bus); if(s==null || !device.equals("view")) return Double.NaN;
        CraftFrame f=s.frame;
        return switch(port) {
            case "used" -> f.live() && !f.manual() ? 1 : 0;
            case "abs_view_x" -> f.lookX(); case "abs_view_y" -> f.lookY(); case "abs_view_z" -> f.lookZ();
            default -> Double.NaN;
        };
    }
    public static double write(Object bus, String device, String port, double value) {
        CraftLease s=BUSES.get(bus); if(s==null) return value;
        s.lastOutput=System.nanoTime();
        double result=CraftMix.output(s.frame,device,port,value);
        return Double.isFinite(result) ? result : 0;
    }
}
