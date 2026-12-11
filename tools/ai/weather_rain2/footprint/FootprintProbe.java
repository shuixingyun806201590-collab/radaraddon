package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.weather.*;
import java.io.PrintWriter;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/** Exercises the real helper and exports actual Java density/phase data for independent GLSL. */
public final class FootprintProbe {
    private static int checks;
    private static void check(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[1]); Files.createDirectories(output);
        byte[] shape = Files.readAllBytes(Path.of(args[0]));
        Method prepare = StormCloudFootprint.class.getDeclaredMethod("prepare",long.class,double.class,double.class);
        Method density = StormCloudFootprint.class.getDeclaredMethod("density",double.class);
        Field baseField = StormCloudFootprint.class.getDeclaredField("base");
        Field upperField = StormCloudFootprint.class.getDeclaredField("maximumDensity");
        prepare.setAccessible(true);density.setAccessible(true);baseField.setAccessible(true);upperField.setAccessible(true);
        StormCloudFootprint.clear();
        check(!StormCloudFootprint.belowCloud(0,0,64,0),"unloaded shape stays silent");
        try { StormCloudFootprint.install(new byte[4]);throw new AssertionError("invalid volume accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
        StormCloudFootprint.install(shape);
        check(!StormCloudFootprint.belowCloud(0,Double.NaN,64,0),"NaN position rejected");
        check(!StormCloudFootprint.belowCloud(0,0,Double.POSITIVE_INFINITY,0),"infinite height rejected");
        long[] ticks={0,12719,72000,(1L<<24)+3,Long.MAX_VALUE-3,Long.MIN_VALUE+3};
        int occupied=0,empty=0,index=0;long witnessTick=0;double witnessX=0,witnessZ=0;
        long[] benchTicks=new long[144];double[] benchX=new double[144],benchZ=new double[144];
        WeatherSample weather=new WeatherSample();Random random=new Random(20261211);
        try(PrintWriter columns=new PrintWriter(Files.newBufferedWriter(output.resolve("columns.csv")));
            PrintWriter samples=new PrintWriter(Files.newBufferedWriter(output.resolve("java-density.csv")))) {
            columns.println("index,tick,x,z,base,storm,below64,weatherX,weatherZ,stormX,stormZ,patchLX,patchLZ,patchSX,patchSZ,bodyX,bodyZ,detailX,detailZ,evolution");
            samples.println("index,sample,height,density,upper");
            for(long tick:ticks) {
                int selected=0;
                for(int attempt=0;attempt<20000 && selected<24;attempt++) {
                    double x=(random.nextDouble()-.5)*59999800.0,z=(random.nextDouble()-.5)*59999800.0;
                    RegionalWeatherField.sample(tick,0,x,z,weather);
                    // Strong fronts have a broad anvil almost everywhere; also probe
                    // weaker fringes to include real empty columns instead of assuming
                    // the authoring texture must contain holes in every strong front.
                    if(selected<12 ? weather.storm<.65 : weather.storm<=.001 || weather.storm>=.3)continue;
                    prepare.invoke(null,tick,x,z);double base=baseField.getDouble(null);
                    double first=Double.NaN,peak=0,peakHeight=base;
                    for(int sample=0;sample<=96;sample++) {
                        double y=base+sample*(2800./96),d=(double)density.invoke(null,y);
                        if(d>.01 && !Double.isFinite(first)) first=y;
                        if(d>peak){peak=d;peakHeight=y;}
                        samples.printf(Locale.ROOT,"%d,%d,%.12f,%.12f,%.12f%n",index,sample,y,d,upperField.getDouble(null));
                    }
                    boolean below=StormCloudFootprint.belowCloud(tick,x,64,z);
                    if(Double.isFinite(first)) {
                        occupied++;
                        check(below,"ground listener under occupied column allowed");
                        check(!StormCloudFootprint.belowCloud(tick,x,peakHeight,z),"listener in actual cloud rejected");
                        witnessTick=tick;witnessX=x;witnessZ=z;
                    } else { empty++;check(!below,"empty storm-region column rejected"); }
                    check(!StormCloudFootprint.belowCloud(tick,x,base+2801,z),"listener above storm rejected");
                    columns.printf(Locale.ROOT,"%d,%d,%.12f,%.12f,%.12f,%.12f,%d",index,tick,x,z,base,weather.storm,below?1:0);
                    for(int period:new int[]{96000,384000,192000,80000,40000,7200}) {
                        columns.printf(Locale.ROOT,",%.12f,%.12f",WeatherMotion.phaseX(tick,0,x,period),WeatherMotion.phaseZ(tick,0,z,period));
                    }
                    columns.printf(Locale.ROOT,",%.12f%n",WeatherMotion.evolution(tick,0));
                    benchTicks[index]=tick;benchX[index]=x;benchZ[index]=z;
                    selected++;index++;
                }
                check(selected==24,"enough deterministic storm columns for each world age");
            }
        }
        check(occupied>0 && empty>0,"real shape must contain both cloud and empty columns within storm fronts");
        check(StormCloudFootprint.belowCloud(witnessTick,witnessX,64,witnessZ),"witness restored");
        byte[] emptyShape=new byte[shape.length];
        // R=0 and cells=1 yields normalized shape zero, even under full regional storm coverage.
        for(int i=0;i<emptyShape.length;i+=4){emptyShape[i+1]=emptyShape[i+2]=emptyShape[i+3]=(byte)255;}
        StormCloudFootprint.install(emptyShape);
        check(!StormCloudFootprint.belowCloud(witnessTick,witnessX,64,witnessZ),"resource replacement invalidates same-tick cached coverage");
        StormCloudFootprint.install(shape);
        check(StormCloudFootprint.belowCloud(witnessTick,witnessX,64,witnessZ),"resource restore replaces empty cached coverage");
        StormCloudFootprint.clear();
        check(!StormCloudFootprint.belowCloud(witnessTick,witnessX,64,witnessZ),"reload releases shape and old result");
        StormCloudFootprint.install(shape);
        for(int i=0;i<6000;i++){int at=i%index;StormCloudFootprint.belowCloud(benchTicks[at],benchX[at]+i*.000001,64,benchZ[at]);}
        long[] cold=new long[2048],warm=new long[2048];int voices=16;
        int audibleQueries=0;
        for(int i=0;i<cold.length;i++) {
            int at=i%index;long tick=benchTicks[at];double x=benchX[at]+i*.000001,z=benchZ[at];
            long start=System.nanoTime();boolean audible=StormCloudFootprint.belowCloud(tick,x,64,z);cold[i]=System.nanoTime()-start;
            if(audible)audibleQueries++;
            start=System.nanoTime();for(int voice=0;voice<voices;voice++)StormCloudFootprint.belowCloud(tick,x,64,z);warm[i]=(System.nanoTime()-start)/voices;
        }
        Arrays.sort(cold);Arrays.sort(warm);
        String report=String.format(Locale.ROOT,"{\"checks\":%d,\"columns\":%d,\"occupied\":%d,\"empty\":%d,\"retained_shape_bytes\":%d,\"max_density_evaluations\":103,\"benchmark_queries\":2048,\"benchmark_audible_queries\":%d,\"uncached_p50_ns\":%d,\"uncached_p95_ns\":%d,\"cached_p50_ns\":%d,\"cached_p95_ns\":%d,\"live_game\":false}%n",checks,index,occupied,empty,shape.length,audibleQueries,cold[1024],cold[1945],warm[1024],warm[1945]);
        Files.writeString(output.resolve("java-results.json"),report);System.out.print(report);
    }
}
