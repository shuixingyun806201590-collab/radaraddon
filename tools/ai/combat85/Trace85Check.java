package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.debug.CombatPerfProbe;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Run with -ea and the mapped main classpath. Optional args are prior farmesh CSV files. */
public final class Trace85Check {
    private static final long MS = 1_000_000L;

    static final class Bean implements GarbageCollectorMXBean {
        final String name;
        long n, ms;
        Bean(String name) { this.name = name; }
        @Override public String getName() { return name; }
        @Override public long getCollectionCount() { return n; }
        @Override public long getCollectionTime() { return ms; }
        @Override public String[] getMemoryPoolNames() { return new String[0]; }
        @Override public boolean isValid() { return true; }
        @Override public javax.management.ObjectName getObjectName() { return null; }
    }

    private static Field field(String name) throws Exception {
        var f = DhGroundFrameTrace.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    private static int col(String key) throws Exception { return field(key).getInt(null); }

    public static void main(String[] args) throws Exception {
        if (!Trace85Check.class.desiredAssertionStatus()) throw new AssertionError("use -ea");
        var minor = new Bean("ZGC Minor Cycles");
        var major = new Bean("ZGC Major Cycles");
        var a = new Bean("ZGC Minor Pauses");
        var b = new Bean("ZGC Major Pauses");
        major.n = 15;
        var gc = new FlightTraceGc(List.of(minor, major, a, b));
        long[] counters = new long[6];
        minor.n = 240; major.n += 6; a.n = 738; b.n = 13;
        major.ms = 43285; b.ms = 4;
        gc.sample(counters, 0, 2);
        assert java.util.Arrays.equals(counters, new long[]{997,43289,246,43285,751,4});
        gc.sample(counters, 0, 2);
        assert java.util.Arrays.equals(counters, new long[6]);
        minor.ms = -1;
        gc.sample(counters, 0, 2);
        assert counters[3] == -1 && counters[4] == 0;
        var g1 = new Bean("G1 Young Generation");
        var combined = new FlightTraceGc(List.of(g1));
        g1.n = 2; g1.ms = 51;
        combined.sample(counters, 0, 2);
        assert java.util.Arrays.equals(counters, new long[]{2,51,-1,-1,-1,-1});
        for (int i=0;i<100;i++) {
            assert DhGroundStallSampler.steadyDue(i*MS,3,1500*MS,255,false) == (i>=20 && i<80);
            assert !DhGroundStallSampler.steadyDue(i*MS,2,5000*MS,1,true);
            assert !DhGroundStallSampler.steadyDue(i*MS,4,3999*MS,0,true);
            assert !DhGroundStallSampler.steadyDue(i*MS,5,5000*MS,64,true);
        }
        int width=col("W"), gap=col("C_DETAIL"), ticks=col("C_COMBAT")+CombatPerfProbe.SERVER_TICKS;
        int client=col("C_COMBAT")+CombatPerfProbe.CLIENT_TICKS;
        int start=col("C_START"), whole=col("C_WHOLE"), flags=col("C_CONTEXT");
        long[] sample=new long[36*width];
        for(int i=0;i<36;i++) {
            int j=i*width;
            sample[j+start]=i*50*MS;
            sample[j+whole]=50*MS;
            sample[j+ticks]=i<=18 ? 0 : i==19 ? 1 : i<=29 ? 2 : 1;
            sample[j+client]=1;
        }
        sample[19*width+gap]=912*MS;
        ((long[][])field("pages").get(null))[0]=sample;
        field("n").setInt(null,36);
        field("gc").set(null,gc);
        String report=DhGroundFrameTrace.report();
        assert report.contains("catch_up_windows=1") && report.contains("server=20 client=10");
        sample[10*width+flags]=4;
        assert DhGroundFrameTrace.report().contains("gaps>=150ms=0");
        sample[10*width+flags]=2;
        sample[26*width+flags]=8;
        assert DhGroundFrameTrace.report().contains("complete_windows=0");
        sample[26*width+flags]=0;
        for (int i=20;i<36;i++) sample[i*width+ticks]=1;
        assert DhGroundFrameTrace.report().contains("catch_up_windows=0");
        String[] csv = DhGroundFrameTrace.csv().split("\n");
        assert csv[0].endsWith("," + FlightTraceGc.CSV + "," + com.yourname.radaraddon.debug.AirCombatProbe.CSV
                + ",request_keys_pending,build_dirty_tiers,building_tiers,resident_tiles");
        assert csv[0].split(",",-1).length==csv[1].split(",",-1).length;
        for(String arg:args) {
            var file=Files.readAllLines(Path.of(arg));
            assert csv[0].startsWith(file.get(0)+",");
            var names=List.of(file.get(0).split(","));
            int n=file.size()-1;
            sample=new long[n*width];
            for(int i=0;i<n;i++) {
                String[] row=file.get(i+1).split(",",-1);
                int j=i*width;
                sample[j+start]=Math.round(Double.parseDouble(row[0])*MS);
                sample[j+whole]=Math.round(Double.parseDouble(row[1])*MS);
                sample[j+gap]=Long.parseLong(row[names.indexOf("integrated_end_gap_max_ns")]);
                sample[j+ticks]=Long.parseLong(row[names.indexOf("integrated_ticks")]);
                sample[j+client]=Long.parseLong(row[names.indexOf("client_ticks")]);
                sample[j+flags]=Long.parseLong(row[names.indexOf("context_flags")]);
            }
            long[][] pages=(long[][])field("pages").get(null);
            int words=col("PAGE")*width;
            for(int i=0;i<sample.length;i+=words)
                pages[i/words]=java.util.Arrays.copyOfRange(sample,i,i+words);
            field("n").setInt(null,n);
            DhGroundFrameTrace.report().lines().filter(line->line.startsWith("Integrated recovery") ||
                    line.startsWith("Strongest recovery")).forEach(System.out::println);
        }
        System.out.println("PASS GC, cadence, catch-up, exclusion flags, append-only CSV");
    }
}
