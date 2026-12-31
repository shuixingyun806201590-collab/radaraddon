package com.yourname.radaraddon.campaign.siege;

import com.yourname.radaraddon.campaign.city.CityPlan;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Compact, reproducible objectives in the attack frame. The optional street search is local and bounded. */
public final class SiegeSeeds {
    public static final int MIN_HOUSES = 8;
    private SiegeSeeds() {}

    public static List<SiegeZone> of(CityPlan plan) {
        return layout(plan,plan.cx,plan.cz,plan.radius,plan.squareLevel,0);
    }

    public static List<SiegeZone> fallback(int cx,int cz,int r,int level) {
        return layout(null,cx,cz,r,level,0);
    }

    public static List<SiegeZone> layout(CityPlan plan,int cx,int cz,int r,int level,double angle) {
        return layout(plan,cx,cz,r,level,angle,r<160?3:5);
    }

    static List<SiegeZone> layout(CityPlan plan,int cx,int cz,int r,int level,double angle,int count) {
        double ax=Math.cos(angle), az=Math.sin(angle);
        double front=Math.max(58,Math.min(r*.55,r*1.02-74));
        double wing=Math.max(58,r*.48);
        // In a small town, rotate the two end points off the runway to keep both bases clear.
        double along=Math.min(front,Math.max(0,(front*front+r*r*1.0404-70*70)/(2.04*Math.max(1,r))));
        double side=Math.sqrt(Math.max(0,front*front-along*along));
        double[][] axes=count==3 ? new double[][]{{along,side},{0,0},{-along,-side}}
                : new double[][]{{front,0},{0,wing},{0,0},{0,-wing},{-front,0}};
        List<SiegeZone> out=new ArrayList<>(count);
        int hx=(int)Math.round(r*1.02*ax), hz=(int)Math.round(r*1.02*az);
        for(int i=0;i<count;i++){
            int x=cx+(int)Math.round(axes[i][0]*ax-axes[i][1]*az);
            int z=cz+(int)Math.round(axes[i][0]*az+axes[i][1]*ax);
            int px=x,pz=z,y=level;
            int margin=radius(count,i);
            if(plan!=null){
                int best=Integer.MAX_VALUE;
                int span=Math.min(24,Math.max(1,r/10));
                for(int dx=-span;dx<=span;dx++)for(int dz=-span;dz<=span;dz++){
                    int d=dx*dx+dz*dz;
                    if(d>=best || d>span*span)continue;
                    int a=x+dx,b=z+dz;
                    Integer grade=plan.street.get(CityPlan.cell(a,b));
                    if(grade==null || Math.hypot(a-cx,b-cz)>r-margin
                            || Math.hypot(a-cx-hx,b-cz-hz)<=42+margin
                            || Math.hypot(a-cx+hx,b-cz+hz)<=42+margin)continue;
                    boolean ok=true;
                    for(int j=0;j<count && ok;j++)if(j!=i){
                        int ox=j<i?out.get(j).x:cx+(int)Math.round(axes[j][0]*ax-axes[j][1]*az);
                        int oz=j<i?out.get(j).z:cz+(int)Math.round(axes[j][0]*az+axes[j][1]*ax);
                        ok=Math.hypot(a-ox,b-oz)>margin+radius(count,j)+1;
                    }
                    if(ok){best=d;px=a;pz=b;y=grade;}
                }
            }
            out.add(new SiegeZone(i==count/2?SiegeZone.SQUARE:SiegeZone.HOME,
                    Character.toString((char)('A'+i)),px,pz,y));
        }
        return out;
    }

    static int radius(int count,int i) {
        return count<=3?24:i==count/2?30:26;
    }

    /** 0 north (-z), 1 east (+x), 2 south (+z), 3 west (-x). */
    static int quarter(int dx, int dz) {
        if (Math.abs(dz) >= Math.abs(dx)) return dz < 0 ? 0 : 2;
        return dx > 0 ? 1 : 3;
    }

    public static Set<Long> cityCells(CityPlan plan) {
        return disc(plan.cx,plan.cz,plan.radius);
    }

    public static Set<Long> disc(int cx, int cz, int r) {
        Set<Long> out = new HashSet<>();
        for (int x = cx - r; x <= cx + r; x++)
            for (int z = cz - r; z <= cz + r; z++)
                if (Math.hypot(x - cx, z - cz) <= r) out.add(CityPlan.cell(x, z));
        return out;
    }

    /** Seeds as saved ({@code siegeSeeds}): kind, letter index (-1 none), x, z, level per seed. */
    public static int[] pack(List<SiegeZone> seeds) {
        int[] o = new int[seeds.size() * 5];
        for (int i = 0; i < seeds.size(); i++) {
            SiegeZone s = seeds.get(i);
            o[5 * i] = s.kind;
            o[5 * i + 1] = s.letter.isEmpty() ? -1 : s.letter.charAt(0) - 'A';
            o[5 * i + 2] = s.x;
            o[5 * i + 3] = s.z;
            o[5 * i + 4] = s.level;
        }
        return o;
    }

    /** The saved seeds back; empty when the array does not fit (wrong length, unknown kind). */
    public static List<SiegeZone> unpack(int[] o) {
        List<SiegeZone> out = new ArrayList<>();
        if (o == null || o.length == 0 || o.length % 5 != 0) return out;
        for (int i = 0; i < o.length; i += 5) {
            if (o[i] < 0 || o[i] >= SiegeZone.RADIUS.length || o[i + 1] > 4) return new ArrayList<>();
            out.add(new SiegeZone(o[i], o[i + 1] < 0 ? "" : String.valueOf((char) ('A' + o[i + 1])), o[i + 2], o[i + 3], o[i + 4]));
        }
        return out;
    }

}
