package com.yourname.radaraddon.client.worldmap;

import java.util.List;
import java.util.LinkedHashMap;

/**
 * Extra places the GPS background survey visits (OBS-05): while a replay records, ReplayRecorder posts the recorded hulls' {x, z} each
 * frame and WorldMapEngine's background slots alternate between the player and these, round robin. Empty when nothing records. Pure, client
 * thread. Top-level class.
 */
public final class WorldMapSurveyFocus {
    private static volatile List<double[]> points = List.of();

    private WorldMapSurveyFocus() {
    }

    public static void set(List<double[]> where) {
        if(where==null||where.isEmpty()){points=List.of();return;}
        // Several parked hulls at the same airfield need only one turn in the survey.
        var areas=new LinkedHashMap<Long,double[]>();
        for(double[] point:where) {
            if(point!=null&&point.length>=2&&valid(point[0],point[1]))
                areas.putIfAbsent(area(point[0],point[1]),point);
            if(areas.size()==128)break;
        }
        points=List.copyOf(areas.values());
    }

    public static boolean valid(double x,double z){return Math.abs(x)<=30_000_000&&Math.abs(z)<=30_000_000;}
    /** 1024-block cells align with 8x8 samples at the coarsest recorded survey LOD. */
    public static long area(double x,double z){
        return ((long)(int)Math.floor(x/1024)<<32) | ((int)Math.floor(z/1024)&0xffffffffL);
    }

    /** The cursor-th point (round robin), or null when there are none. */
    public static double[] point(int cursor) {
        List<double[]> p = points;
        return p.isEmpty() ? null : p.get(Math.floorMod(cursor, p.size()));
    }
}
