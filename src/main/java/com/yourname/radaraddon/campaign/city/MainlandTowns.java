package com.yourname.radaraddon.campaign.city;

import java.util.*;
import java.util.function.DoubleBinaryOperator;

/** Detached search. Rank empty land using the saved continent guide before querying generator columns. */
public final class MainlandTowns {
    private MainlandTowns(){}
    public static int[] pick(CityTerrain t,double[] xs,double[] zs,List<double[]> avoid,List<int[]> towns,
                             int base,long seed,DoubleBinaryOperator coast) {
        int big=(int)Math.floor(base*CitySiting.MAX_GROWTH);
        double x0=Arrays.stream(xs).min().orElse(0),x1=Arrays.stream(xs).max().orElse(0);
        double z0=Arrays.stream(zs).min().orElse(0),z1=Arrays.stream(zs).max().orElse(0);
        boolean shore=coast!=null && towns.size()%3==1;
        SplittableRandom rng=new SplittableRandom(seed);
        List<double[]> ranked=new ArrayList<>();
        for(int i=0;i<48;i++)for(int j=0;j<48;j++){
            int x=(int)Math.round(x0+(i+rng.nextDouble())*(x1-x0)/48);
            int z=(int)Math.round(z0+(j+rng.nextDouble())*(z1-z0)/48);
            if(!CitySiting.inside(xs,zs,x,z)||CitySiting.border(xs,zs,x,z)<big)continue;
            double d=coast==null?300:coast.applyAsDouble(x,z);
            if(d<0)continue;
            double gap=Math.hypot(x1-x0,z1-z0);
            for(int[] city:towns)gap=Math.min(gap,Math.hypot(x-city[0],z-city[1])-city[2]-big);
            if(gap<CitySiting.TOWN_GAP)continue;
            // Keep inland choices clear of the ocean strip, and regularly look for a port site.
            double merit=gap*(shore && d>=45 && d<=175 ? 1.7 : !shore && d<180 ? .64 : 1);
            double access=t.accessBonus(x,z,base);
            if(access<0)continue;
            ranked.add(new double[]{x,z,merit+access,d});
        }
        ranked.sort((a,b)->Double.compare(b[2],a[2]));
        int probed=0;
        double best=Double.POSITIVE_INFINITY;
        int[] result=null;
        outer:for(double[] candidate:ranked) {
            if(Thread.currentThread().isInterrupted())return null;
            int x=(int)candidate[0],z=(int)candidate[1];
            for(double[] a:avoid)if(Math.hypot(a[0]-x,a[1]-z)<a[2]+big)continue outer;
            if(++probed>48 || result!=null && probed>12)break;
            double score=CitySiting.score(t,x,z,base);
            if(!Double.isFinite(score))continue;
            score-=candidate[2]/500;
            if(shore && candidate[3]<180)score-=3;
            if(score>=best)continue;
            int radius=CitySiting.radius(t,x,z,base);
            if(radius>base && t.accessBonus(x,z,radius)<0)continue;
            if(!CitySiting.hasDryWay(t,x,z,radius))continue;
            best=score;
            result=new int[]{x,z,0,radius,-1};
        }
        return result;
    }
}
