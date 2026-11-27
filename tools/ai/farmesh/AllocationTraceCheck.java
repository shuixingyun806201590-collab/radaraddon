package com.yourname.radaraddon.dhground.client;

public final class AllocationTraceCheck {
    private static volatile byte[] sink;
    public static void main(String[] args) throws Exception {
        DhGroundAllocationTrace trace=new DhGroundAllocationTrace(System.nanoTime());
        trace.start(); trace.start();
        if(Boolean.getBoolean("radar.farmesh.trace.noAllocations")) {
            if(!trace.report().contains("disabled; captures 0")) throw new AssertionError(trace.report());
            trace.stop();
            System.out.println("disabled PASS");
            return;
        }
        Thread.currentThread().setName("farmesh-test-allocator");
        long end=System.nanoTime()+3_200_000_000L;
        while(System.nanoTime()-end<0) { sink=new byte[65536]; Thread.sleep(2); }
        trace.stop(); Thread.sleep(100);
        String report=trace.report();
        System.out.println(report);
        if(!report.contains("farmesh-test-allocator") || !report.contains("observed_total=")) throw new AssertionError("no allocator evidence");
        if(report.lines().filter(x->x.startsWith("t=")).count()>3) throw new AssertionError("too many windows");
        System.out.println("enabled PASS");
    }
}
