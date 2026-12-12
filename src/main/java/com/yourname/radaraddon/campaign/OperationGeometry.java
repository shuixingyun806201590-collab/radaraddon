package com.yourname.radaraddon.campaign;

import java.util.*;

/** World coordinates. The mainland outline is clipped by each pair's bisector. */
public final class OperationGeometry {
    private OperationGeometry() {}
    public static final int SIZE = 144, RELIEF = 384;
    public static int[] district(int[] border, int x, int z, List<int[]> towns) {
        List<double[]> poly = new ArrayList<>();
        for (int i=0;i<border.length;i+=2) poly.add(new double[]{border[i],border[i+1]});
        for (int[] b : towns) {
            double dx=b[0]-x, dz=b[1]-z, h=(dx*dx+dz*dz)/2;
            if (h==0 || poly.isEmpty()) continue;
            List<double[]> next=new ArrayList<>();
            double[] a=poly.get(poly.size()-1);
            double da=(a[0]-x)*dx+(a[1]-z)*dz-h;
            for(double[] p:poly) {
                double dp=(p[0]-x)*dx+(p[1]-z)*dz-h;
                if ((dp>0)!=(da>0)) {
                    double t=da/(da-dp);
                    next.add(new double[]{a[0]+t*(p[0]-a[0]),a[1]+t*(p[1]-a[1])});
                }
                if(dp<=0) next.add(p);
                a=p; da=dp;
            }
            poly=next;
        }
        int[] out=new int[poly.size()*2]; int i=0;
        for(double[] p:poly) {out[i++]=(int)Math.round(p[0]);out[i++]=(int)Math.round(p[1]);}
        return out;
    }
    public static boolean borders(int[] a,int[] b) {return borders(a,b,(x,z)->true);}
    static boolean borders(int[] a,int[] b,java.util.function.BiPredicate<Double,Double> passable) {
        for(int i=0;i<a.length;i+=2) for(int j=0;j<b.length;j+=2) {
            int n=(i+2)%a.length,m=(j+2)%b.length;
            if (Math.hypot(a[i]-a[n],a[i+1]-a[n+1])<2) continue;
            if (a[i]==b[m] && a[i+1]==b[m+1] && a[n]==b[j] && a[n+1]==b[j+1]) {
                int samples=Math.max(2,Math.min(512,(int)(Math.hypot(a[i]-a[n],a[i+1]-a[n+1])/48)));
                for(int k=0;k<samples;k++) {
                    double t=(k+.5)/samples;
                    if(passable.test(a[i]+t*(a[n]-a[i]),a[i+1]+t*(a[n+1]-a[i+1])))return true;
                }
            }
        }
        return false;
    }
    static String mode(boolean held, boolean locked, boolean land, boolean coast, boolean known) {
        return held?"已占领":locked?"首都未解锁":land?"地面战":coast?"登陆战":known?"空降作战":"待测绘";
    }
    // Outline the union of streets and lots, preserving inlets and disconnected piers.
    static void trace(byte[] map) {
        int s=SIZE;
        for(int i=0;i<s*s;i++) if(map[i]<=1) {
            for(int dy=-1;dy<=1;dy++) for(int dx=-1;dx<=1;dx++) {
                int p=i+dy*s+dx;
                if(p>=0 && p<map.length && i%s+dx>=0 && i%s+dx<s && ((map[p]>=3 && map[p]<=5)||map[p]==7))
                    map[i]=6;
            }
        }
    }
}
