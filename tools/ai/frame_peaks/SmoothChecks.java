package com.yourname.radaraddon.client.perf;

import com.yourname.radaraddon.world.TerrainPacing;
import java.nio.file.*;
import java.util.*;

public final class SmoothChecks {
    public static void main(String[] args) throws Exception {
        UUID host = UUID.randomUUID();
        long t = 10_000_000_000L;
        TerrainPacing.frame(t,false,host,false);
        assert TerrainPacing.renderPressure(t+17_999_999)==0;
        assert TerrainPacing.renderPressure(t+18_000_000)==1;
        assert TerrainPacing.renderPressure(t+28_000_000)==2;
        assert TerrainPacing.integrated(t+28_000_000)==0;
        for (int i=0; i<8; i++) TerrainPacing.ship();
        assert TerrainPacing.renderPressure(t+1)==1;
        for (int i=0; i<16; i++) TerrainPacing.ship();
        assert TerrainPacing.renderPressure(t+1)==2;
        TerrainPacing.frame(t+=16_000_000,false,host,false);
        assert TerrainPacing.integrated(t)==2;
        TerrainPacing.contention(t);
        assert TerrainPacing.contended(t+1) && !TerrainPacing.contended(t+600_000_000);
        TerrainPacing.frame(++t,true,null,false);
        assert !TerrainPacing.contended(t);
        TerrainPacing.frame(++t,false,null,false);
        TerrainPacing.contention(t);
        TerrainPacing.entities(12_000_000);
        assert !TerrainPacing.contended(t) && TerrainPacing.renderPressure(t)==2;
        TerrainPacing.frame(t+=15_000_000,false,null,false);
        assert TerrainPacing.renderPressure(t)==2;
        TerrainPacing.frame(t+=15_000_000,false,null,false);
        assert TerrainPacing.renderPressure(t)==0;
        TerrainPacing.frame(++t,true,null,false);
        assert TerrainPacing.renderPressure(t)==0;
        assert WorldRenderWindow.mayPrepare();
        WorldRenderWindow.begin();
        assert WorldRenderWindow.mayPrepare();
        assert !WorldRenderWindow.verified();
        WorldRenderWindow.beforeCull();
        assert WorldRenderWindow.verified();
        assert WorldRenderWindow.consumeCamera();
        assert !WorldRenderWindow.consumeCamera();
        WorldRenderWindow.afterCull();
        WorldRenderWindow.begin();
        assert !WorldRenderWindow.consumeCamera();
        WorldRenderWindow.beforeCull();
        WorldRenderWindow.afterCull();
        assert !WorldRenderWindow.consumeCamera();
        WorldRenderWindow.end();
        assert !WorldRenderWindow.mayPrepare();
        UploadTuner.Lane lane = new UploadTuner().lane(4096);
        UploadBackoff.observe(4096,false,13_000_000,t);
        assert UploadBackoff.preferNamed(4096,t);
        assert !UploadBackoff.choose(lane,4096,t);
        lane.record(true,4096,100);
        assert UploadBackoff.choose(lane,4096,t);
        assert !UploadBackoff.preferNamed(8192,t);
        assert !UploadBackoff.preferNamed(4096,t+250_000_000);
        UploadBackoff.observe(4096,true,20_000_000,++t);
        assert !UploadBackoff.avoid(4096,t) && !UploadBackoff.preferNamed(4096,t);
        UploadBackoff.observe(4096,false,13_000_000,++t);
        assert !UploadBackoff.preferNamed(4096,t);
        t+=2_100_000_000L;
        UploadBackoff.observe(4096,false,13_000_000,t);
        for(int i=0;i<3;i++) lane.unavailable();
        assert !UploadBackoff.choose(lane,4096,t);
        FlightTraceContext.reset();
        FlightTraceContext.corrected(t);
        FlightTraceContext.pause(true);
        FlightTraceContext.pause(false);
        assert FlightTraceContext.interval(t,true,2,1)==15;
        assert FlightTraceContext.interval(t+1,false,1,1)==8;
        assert FlightTraceContext.interval(t+1_500_000_000,false,1,1)==0;
        FlightTraceContext.reset();
        if(args.length>0) replay(Path.of(args[0]));
        FlightTraceContext.sparkStop();
        assert FlightTraceContext.interval(System.nanoTime(),false,1,1)==16;
        System.out.println("PASS smooth checks");
    }

    // Replay only flags recorded in the legacy trace. Never guess new context.
    private static void replay(Path p) throws Exception {
        var result = new FlightTraceContext.Summary(40000);
        try (var lines = Files.newBufferedReader(p)) {
            List<String> header = Arrays.asList(lines.readLine().split(","));
            int f = header.indexOf("flip_calls"), r = header.indexOf("poll_calls"), g = header.indexOf("gap_2s");
            String line;
            while ((line = lines.readLine()) != null) {
                String[] fields = line.split(",",-1);
                int flags = FlightTraceContext.interval(1,fields[g].equals("1"),Long.parseLong(fields[f]),Long.parseLong(fields[r]));
                result.add(Math.round(Double.parseDouble(fields[1])*1e6),flags);
            }
        }
        String report = result.report();
        System.out.print(report);
        assert report.contains("n=39523 ") && report.contains("over100=71 ");
    }
}
