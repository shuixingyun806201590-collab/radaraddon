package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.weather.WeatherMotion;
import java.io.PrintWriter;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/** Independent reviewer probe: denser eye heights and nonzero camera-to-player offsets. */
public final class ExtendedFootprintProbe {
    public static void main(String[] args) throws Exception {
        Path output=Path.of(args[2]);Files.createDirectories(output);
        StormCloudFootprint.install(Files.readAllBytes(Path.of(args[0])));
        Method prepare=StormCloudFootprint.class.getDeclaredMethod("prepare",long.class,double.class,double.class);
        Method density=StormCloudFootprint.class.getDeclaredMethod("density",double.class);
        Field upper=StormCloudFootprint.class.getDeclaredField("maximumDensity");
        prepare.setAccessible(true);density.setAccessible(true);upper.setAccessible(true);
        List<String> rows=Files.readAllLines(Path.of(args[1]));
        try(PrintWriter columns=new PrintWriter(Files.newBufferedWriter(output.resolve("columns.csv")));
            PrintWriter samples=new PrintWriter(Files.newBufferedWriter(output.resolve("samples.csv")))) {
            columns.println("index,tick,x,z,base,storm,offsetX,offsetZ,weatherX,weatherZ,stormX,stormZ,patchLX,patchLZ,patchSX,patchSZ,bodyX,bodyZ,detailX,detailZ,evolution");
            samples.println("index,sample,height,lower,upper,allows");
            for(int row=1;row<rows.size();row+=2) {
                String[] p=rows.get(row).split(",");
                int index=Integer.parseInt(p[0]);long tick=Long.parseLong(p[1]);
                double x=Double.parseDouble(p[2]),z=Double.parseDouble(p[3]),base=Double.parseDouble(p[4]);
                double ox=switch(index%8){case 0->0;case 2->3.75;case 4->4096.125;default->-8191.875;};
                double oz=switch(index%8){case 0->0;case 2->-3.625;case 4->-2048.375;default->6144.625;};
                columns.printf(Locale.ROOT,"%d,%d,%.12f,%.12f,%.12f,%.12f,%.12f,%.12f",index,tick,x,z,base,Double.parseDouble(p[5]),ox,oz);
                for(int period:new int[]{96000,384000,192000,80000,40000,7200})
                    columns.printf(Locale.ROOT,",%.12f,%.12f",WeatherMotion.phaseX(tick,0,x-ox,period),WeatherMotion.phaseZ(tick,0,z-oz,period));
                columns.printf(Locale.ROOT,",%.12f%n",WeatherMotion.evolution(tick,0));
                for(int sample=0;sample<=512;sample++) {
                    double y=base-128+sample*6.25;
                    prepare.invoke(null,tick,x,z);double lo=(double)density.invoke(null,y),hi=upper.getDouble(null);
                    boolean allowed=StormCloudFootprint.belowCloud(tick,x,y,z);
                    samples.printf(Locale.ROOT,"%d,%d,%.12f,%.12f,%.12f,%d%n",index,sample,y,lo,hi,allowed?1:0);
                }
            }
        }
    }
}
