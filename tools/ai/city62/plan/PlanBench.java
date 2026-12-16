package com.yourname.radaraddon.campaign.city;

import java.lang.management.ManagementFactory;
import java.util.*;

/** No game, world directory, or server involved. Arguments radius[:seed[:terrain[:version]]]. */
public final class PlanBench {
    static final Map<String,Integer> counts = new HashMap<>();
    private static volatile boolean running;
    static long hash=0;
    static void add(long n) { hash = hash * 0x9e3779b97f4a7c15L + n; }
    public static void main(String[] args) throws Exception {
        final Thread worker = Thread.currentThread();
        running = Boolean.getBoolean("sample");
        Thread sampler = new Thread(() -> {
            int total=0;
            while (running) {
                var frames=worker.getStackTrace();
                if (frames.length==0) continue;
                total++;
                int found=0;
                var methods=new HashSet<String>();
                for (var f : frames) {
                    if (!f.getClassName().contains(".campaign.")) continue;
                    String key=f.getClassName().replaceAll("^.*\\.","")+"."+f.getMethodName();
                    if (found++==0) counts.merge("* "+key+":"+f.getLineNumber(),1,Integer::sum);
                    if (methods.add(key)) counts.merge(key,1,Integer::sum);
                }
                try {Thread.sleep(4);}catch(InterruptedException ignored){break;}
            }
            System.out.println("Samples: "+total);
        });
        if (running) sampler.start();
        try {
            for (String arg : args) run(arg);
        } finally {
            if (running) {
                running=false;
                sampler.join();
                counts.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed())
                    .limit(50).forEach(System.out::println);
            }
        }
    }
    static void run(String arg) {
        String[] parts=arg.split(":");
        int r=Integer.parseInt(parts[0]), n=CityHeights.span(r);
        long seed=parts.length>=2?Long.parseLong(parts[1]):1234;
        String type=parts.length>=3?parts[2]:"flat";
        int cx="flat".equals(type)?0:-12037, cz="flat".equals(type)?0:14281;
        CityHeights h = new CityHeights(cx-n/2,cz-n/2,n,63);
        Arrays.fill(h.ground,70);
        if ("hill".equals(type)) {
            for (int i=0;i<n;i++) for (int j=0;j<n;j++)
                h.ground[i*n+j] = 70 + (int)Math.round(6*Math.sin(i*.08)+2*Math.cos(j*.07));
        } else if ("coast".equals(type)) {
            for (int i=0;i<n;i++) for (int j=0;j<n;j++)
                if (i < n/2 - r/2 + 4*Math.cos(j*.06)) {
                    h.ground[i*n+j]=59;
                    h.water[i*n+j]=63;
                }
        } else if ("river".equals(type)) {
            for (int i=0;i<n;i++) for (int j=0;j<n;j++) {
                boolean wet=Math.abs(j-n/2-67)<13;
                h.ground[i*n+j]=wet?54:66;
                if (wet) h.water[i*n+j]=63;
            }
        } else if ("road".equals(type)) {
            for (int dz=-r;dz<=r;dz++) h.reserveRoad(cx+r-25+dz/12,cz+dz,7,cx+r+12,cz);
        } else if (!"flat".equals(type)) throw new IllegalArgumentException("terrain "+type);
        var params=new CityParams();
        if (parts.length>=4) CityPlanner.forVersion(params,Integer.parseInt(parts[3]));
        params.radius=r;
        params.capital=CityParams.capitalRadius(r);
        params.province=CityIdentity.mainlandProvince(seed,cx,cz);
        var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        long tid=Thread.currentThread().getId();
        long bytes=bean.getThreadAllocatedBytes(tid), start=System.nanoTime(), cpu=bean.getCurrentThreadCpuTime();
        var plan=CityPlanner.plan(h,params,cx,cz,cx+("road".equals(type)?-r-12:r+(params.capital?6:12)),cz,"river".equals(type)?66:70,seed);
        long elapsed=System.nanoTime()-start;
        cpu=bean.getCurrentThreadCpuTime()-cpu;
        bytes=bean.getThreadAllocatedBytes(tid)-bytes;
        hash=0;
        plan.forEach((x,y,z,id) -> { add(x);add(y);add(z);add(id.hashCode()); });
        for (String state : plan.palette) add(state.hashCode());
        plan.street.forEach((cell,y)->{add(cell);add(y);});
        for (var set : List.of(plan.footprint,plan.lots,plan.farm,plan.nature,plan.ponds,plan.earthTurf,plan.rail,plan.harbour)) {
            add(set.size());
            for (Long cell : set) add(cell);
        }
        if (Boolean.getBoolean("includeLog")) for (var line : plan.log) add(line.replaceAll("[0-9]+ ms", "ms").hashCode());
        if (plan.size()==0) throw new AssertionError(plan.log);
        System.out.printf(Locale.ROOT,"%s blocks=%d houses=%d streets=%d hash=%016x allocatedMiB=%d ms=%.0f cpuMs=%.0f%n",
            arg,plan.size(),plan.houses.size(),plan.streets.size(),hash,bytes>>20,elapsed*1.e-6,cpu*1.e-6);
    }
}
