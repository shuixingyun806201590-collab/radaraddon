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

    public static Map<Column,Integer> cut(ContinentGuide g, double playerX, double playerZ, Probe probe) {
        double best=224*224;
        int reach=-1;
        for(int r=0;r<g.reaches();r++){
            int i=g.reachEnd(r)-1;
            if(i<g.reachStart(r)||g.pointLevel(i)!=63||g.coast(g.pointX(i),g.pointZ(i))>120)continue;
            double d=Math.hypot(g.pointX(i)-playerX,g.pointZ(i)-playerZ);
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
        double ox=g.pointX(end-1),oz=g.pointZ(end-1),width=g.pointWidth(end-1);
        int firstSea=0;
        double[] water=new double[6];
        for(int i=first;i<Math.min(first+192,points.size());i++){
            double[] p=points.get(i);
            int cx=(int)Math.round(p[0]),cz=(int)Math.round(p[1]);
            if(g.water(cx,cz,water)&&water[0]<0)continue;
            if(probe.sea(cx,cz)&&probe.sea(cx-5,cz)&&probe.sea(cx+5,cz)
                    &&probe.sea(cx,cz-5)&&probe.sea(cx,cz+5)){
                firstSea=i;break;
            }
        }
        if(firstSea==0)throw new IllegalArgumentException("未找到连续外海，已取消");
        double[] sea=points.get(firstSea);
        double length=Math.hypot(sea[0]-ox,sea[1]-oz);
        double ux=(sea[0]-ox)/length,uz=(sea[1]-oz)/length;
        int upstream=Math.max(g.reachStart(reach),end-30);
        double lateral=(g.pointZ(upstream)-oz)*ux-(g.pointX(upstream)-ox)*uz;
        lateral=Math.max(-.22*width,Math.min(.22*width,lateral));
        // Project every integer column once. Sweep from a full cross-section upstream
        // of the round cap to a submerged fan beyond the sandbar. No disc-shaped end.
        double start=-.52*width, finish=length+.53*width;
        int radius=(int)Math.ceil(.92*width);
        Map<Column,Integer> beds=new LinkedHashMap<>();
        boolean alongX=Math.abs(ux)>Math.abs(uz);
        int sign=(alongX?ux:uz)<0?-1:1;
        for(int i=-radius*2;i<=finish+radius;i++){
            double centre=i*sign/(alongX?ux:uz);
            for(int j=-2*radius;j<=2*radius;j++){
                int x=(int)Math.round(ox+centre*ux)+(alongX?0:j);
                int z=(int)Math.round(oz+centre*uz)+(alongX?j:0);
                double d=(x-ox)*ux+(z-oz)*uz;
                if(d<start||d>finish)continue;
                double fan=ContinentShaping.smoothstep(start,finish,d);
                double bend=lateral*(1-ContinentShaping.smoothstep(start,length*.42,d))
                        +.047*width*StrictMath.sin(d*4/width);
                double side=(z-oz)*ux-(x-ox)*uz-bend;
                double half=width*(.51+.31*fan+.024*StrictMath.sin(d*5/width+Math.signum(side)*1.6));
                double t=Math.abs(side)/half;
                if(t>1)continue;
                double depth=(1-ContinentShaping.smoothstep(.17,1,t))
                        *(1-ContinentShaping.smoothstep(length*.64,finish,d));
                int bed=61-(int)Math.round(15*depth);
                beds.put(new Column(x,z),bed);
            }
        }
        return beds;
    }
}
