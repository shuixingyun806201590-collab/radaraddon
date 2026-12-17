package com.yourname.radaraddon.worldgen.continent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Dry-run geometry for an operator-selected old beach. Never changes the saved guide. */
public final class EstuaryRoute {
    private EstuaryRoute() {}
    public record Column(int x, int z) {}
    public interface Probe { boolean sea(int x,int z); }

    public static Map<Column,Integer> cut(ContinentGuide g, double x, double z, Probe probe) {
        double best=224*224;
        int reach=-1;
        for(int r=0;r<g.reaches();r++){
            int i=g.reachEnd(r)-1;
            if(i<g.reachStart(r)||g.pointLevel(i)!=63||g.coast(g.pointX(i),g.pointZ(i))>120)continue;
            double d=Math.hypot(g.pointX(i)-x,g.pointZ(i)-z);
            if(d*d>=best)continue;
            boolean join=false;
            for(int j=0;j<g.reaches();j++){
                int a=g.reachStart(j);
                if(a<g.reachEnd(j)&&g.pointX(a)==g.pointX(i)&&g.pointZ(a)==g.pointZ(i)){join=true;break;}
            }
            if(!join){reach=r;best=d*d;}
        }
        if(reach<0)throw new IllegalArgumentException("请靠近旧河口，距离末端 224 格以内");
        int end=g.reachEnd(reach);
        List<double[]> points=new ArrayList<>();
        for(int i=Math.max(g.reachStart(reach),end-15);i<end;i++)
            points.add(new double[]{g.pointX(i),g.pointZ(i),g.pointWidth(i),g.pointLevel(i)});
        int first=points.size();
        ContinentGuideBuilder.extendMouth(g,points);
        int open=0;
        double[] water=new double[6];
        Map<Column,Integer> beds=new LinkedHashMap<>();
        for(int i=first;i<Math.min(first+128,points.size());i++){
            double[] p=points.get(i);
            int cx=(int)Math.round(p[0]),cz=(int)Math.round(p[1]);
            boolean near=g.water(cx,cz,water);
            boolean river=near&&water[0]<0;
            if(!river && probe.sea(cx,cz) && probe.sea(cx-5,cz) && probe.sea(cx+5,cz)
                    && probe.sea(cx,cz-5) && probe.sea(cx,cz+5)) open++;
            else open=0;
            // Begin just inside the old bed, fan out on the seaward side.
            if(river && water[0]<-10)continue;
            // A slightly asymmetric S bend, with broad transitions into both bodies of water.
            double along=i-first;
            double shift=4.2*StrictMath.sin(along*.16)+1.7*StrictMath.sin(along*.31);
            double[] prev=points.get(i-1);
            cx-=(int)Math.round((p[1]-prev[1])*.5*shift);
            cz+=(int)Math.round((p[0]-prev[0])*.5*shift);
            int radius=(int)Math.round(11.5+2*StrictMath.cos(along*.18)
                    +(near?6*Math.max(0,1-(water[0]+10)/17):0)+open*1.45);
            for(int u=-radius;u<=radius;u++)for(int v=-radius;v<=radius;v++){
                double t=(double)(u*u+v*v)/(radius*radius);
                if(t<=1)beds.merge(new Column(cx+u,cz+v),57+(int)(4*t),Math::min);
            }
            if(open>=5)return beds;
        }
        throw new IllegalArgumentException("未找到连续外海，已取消");
    }
}
