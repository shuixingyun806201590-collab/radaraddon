package com.yourname.radaraddon.campaign.siege;

import com.yourname.radaraddon.campaign.city.CityPlan;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Capture areas are discs. Links describe accessible approaches, not a shared polygon edge. */
public final class SiegeSectors {
    public final List<SiegeZone> zones;
    public final SiegeLayout layout;
    public final Map<Long,Integer> owner=new HashMap<>();
    public final int[] size;
    public final boolean[][] touch;
    public final List<List<List<int[]>>> outlines=new ArrayList<>();
    public final int[] radius;
    public final int[][] links;

    private SiegeSectors(List<SiegeZone> seeds,Set<Long> cells,SiegeLayout layout) {
        this.layout=layout;
        zones=List.copyOf(seeds);
        int n=zones.size();
        size=new int[n];
        touch=new boolean[n][n];
        radius=new int[n];
        links=new int[n][];
        for(int i=0;i<n;i++){
            SiegeZone z=zones.get(i);
            int r=radius[i]=SiegeSeeds.radius(layout==null?0:layout.radius,n,i);
            for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++){
                if(dx*dx+dz*dz>r*r)continue;
                long key=CityPlan.cell(z.x+dx,z.z+dz);
                if((cells==null || cells.contains(key)) && owner.putIfAbsent(key,i)==null)size[i]++;
            }
            // Small closed rings keep the existing map reader usable during the server rollout.
            List<int[]> ring=new ArrayList<>(33);
            for(int k=0;k<=32;k++){
                double a=k*Math.PI/16;
                ring.add(new int[]{z.x+(int)Math.round(r*Math.cos(a)),z.z+(int)Math.round(r*Math.sin(a))});
            }
            outlines.add(List.of(ring));
        }
        // Connect the centre to every approach and join neighbouring flanks around the perimeter.
        int hub=n/2;
        for(int i=0;i<n;i++)if(zones.get(i).kind==SiegeZone.SQUARE)hub=i;
        for(int i=0;i<n;i++)if(i!=hub){
            touch[i][hub]=touch[hub][i]=true;
            if(n<=3)continue;
            SiegeZone a=zones.get(i),c=zones.get(hub);
            for(int j=0;j<i;j++)if(j!=hub){
                SiegeZone b=zones.get(j);
                double gap=Math.hypot(a.x-b.x,a.z-b.z);
                double via=Math.hypot(a.x-c.x,a.z-c.z)+Math.hypot(b.x-c.x,b.z-c.z);
                if(gap<via*.92)touch[i][j]=touch[j][i]=true;
            }
        }
        for(int i=0;i<n;i++){
            int count=0;
            for(boolean connected:touch[i])if(connected)count++;
            links[i]=new int[count];
            for(int j=0,k=0;j<n;j++)if(touch[i][j])links[i][k++]=j;
        }
    }

    public int at(int x,int z){ return owner.getOrDefault(CityPlan.cell(x,z),-1); }
    public static SiegeSectors of(CityPlan plan){
        SiegeLayout layout=SiegeSeeds.preview(plan);
        return layout==null?circles(List.of()):circles(layout);
    }

    public boolean withinWatch(int index,double x,double z){
        if(index<0 || index>=zones.size())return false;
        SiegeZone zone=zones.get(index);
        double dx=x-zone.x-.5,dz=z-zone.z-.5,r=radius[index]*.75;
        return dx*dx+dz*dz<=r*r;
    }
    public static SiegeSectors circles(SiegeLayout layout){ return new SiegeSectors(layout.zones,null,layout); }
    public static SiegeSectors circles(List<SiegeZone> zones){ return new SiegeSectors(zones,null,null); }
    public static SiegeSectors cut(List<SiegeZone> zones,Set<Long> cells){ return new SiegeSectors(zones,cells,null); }
}
