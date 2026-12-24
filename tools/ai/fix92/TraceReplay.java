package com.yourname.radaraddon.world;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;

/** Use numeric farmesh frames CSV and actual heap maximum in MiB. Estimates
 * signal coverage only. Does not model a player's route or saved frame time. */
public final class TraceReplay {
    public static void main(String[] args) throws Exception {
        long now = 10_000_000_000L;
        double threshold = Double.parseDouble(args[1]) * 0.9;
        UUID host = UUID.randomUUID();
        TerrainPacing.frame(now, false, host, false);
        int total=0, hot=0, stalls=0, prior=0, packets=0, protectedPkts=0;
        try (var input = Files.newBufferedReader(Path.of(args[0]))) {
            var keys = Arrays.asList(input.readLine().replace("\ufeff","").split(","));
            for (String s; (s = input.readLine()) != null;) {
                String[] p = s.split(",");
                long duration = (long)(Double.parseDouble(p[keys.indexOf("whole_ms")]) * 1e6);
                int arrivals = Integer.parseInt(p[keys.indexOf("chunk_packet_calls")]);
                long cost = Long.parseLong(p[keys.indexOf("chunk_packet_ns")]);
                boolean was = TerrainPacing.streaming(host,now);
                boolean reset = Integer.parseInt(p[keys.indexOf("context_flags")]) != 0;
                for (int i=0; i<arrivals; i++) TerrainPacing.packet(Math.max(1,cost/arrivals), now+i+1);
                now += duration;
                TerrainPacing.frame(now,reset,host,Double.parseDouble(p[keys.indexOf("heap_used_mb")])>=threshold);
                if (reset) continue;
                total++;
                packets+=arrivals;
                if (was) {
                    hot++;
                    protectedPkts+=arrivals;
                }
                if (duration>100_000_000) {
                    stalls++;
                    if (was) prior++;
                }
            }
        }
        System.out.printf("Signal before frame %d/%d, before long frames %d/%d, packets %d/%d%n",
                hot,total,prior,stalls,protectedPkts,packets);
    }
}
