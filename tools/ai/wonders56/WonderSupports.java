package com.yourname.radaraddon.worldgen.continent;

import static java.lang.Math.*;

/**
 * Face-connected support of every occupied voxel above each opening. A single
 * column consists of ground, possibly a window, and at most one upper interval.
 * Flooding those intervals instead of unpacking a 3-D volume keeps memory bounded.
 * Run with a count of extra rotated samples and optional one-based wonder numbers.
 */
public final class WonderSupports {
    private final WonderColumn column=new WonderColumn();
    private int[] base, lo, hi, queue, step;
    private boolean[] seen;
    private int n, samples, failures;
    private long floating, worst;

    private static int ground(WonderSite site,int x,int z){
        // Same terrain as WonderShots, only used in the gallery test.
        long key=site.key();
        double a=WonderSite.noise(key^2157,x/94.,z/94.);
        double b=WonderSite.noise(key^837,x/28.,z/28.);
        double q=WonderSite.noise(key^597,x/11.,z/11.);
        double fringe=WonderSite.smooth(.72,1.42,hypot(x,z)/site.radius());
        if(site.index()/8==6)return (int)round(63+max(-21,min(10,(.07*site.radius()-z+18*a+9*b)*.117))+1.6*b+q);
        return (int)round(67+2.6*a+b+.53*q+fringe*(11+10*a+4*b));
    }

    private void pushSeed(int first,int i){
        queue[first]=i;
        seen[i]=true;
    }
    private int flood(int end){
        for(int k=0;k<end;k++){
            int i=queue[k];
            for(int d:step){
                int j=i+d;
                if(!seen[j]&&hi[j]>=lo[i]&&hi[i]>=lo[j])pushSeed(end++,j);
            }
        }
        return end;
    }
    private void test(int num,int trial){
        int id=num-1;
        long key=trial==0?WonderSite.hash(564317,73,id):WonderSite.hash(432412,trial,id);
        var site=WonderSite.create(id,0,0,key,trial*.671);
        if(Boolean.getBoolean("havens"))site=WonderHaven.attach(site,null);
        int r=site.radius()+1;
        n=r*2+1;
        int count=n*n;
        if(base==null||base.length<count){
            base=new int[count]; lo=new int[count]; hi=new int[count];
            queue=new int[count]; seen=new boolean[count];
        }
        step=new int[]{-n,-1,1,n};
        for(int z=-r;z<=r;z++)for(int x=-r;x<=r;x++){
            int i=(z+r)*n+x+r;
            column.sample(site,x,z,1);
            int floor=trial==0?ground(site,x,z):WonderColumn.FLOOR-1;
            base[i]=max(floor,min(column.top,column.opening-1));
            lo[i]=max(column.lintel,base[i]+1);
            hi[i]=column.top;
            seen[i]=lo[i]>hi[i];
        }
        int end=0;
        for(int i=0;i<count;i++){
            if(seen[i])continue;
            if(lo[i]<=base[i]+1||lo[i]<=max(max(base[i-1],base[i+1]),max(base[i-n],base[i+n])))
                pushSeed(end++,i);
        }
        flood(end);
        int groups=0, orphans=0, largest=0, at=0, cells=0;
        for(int i=0;i<count;i++)if(!seen[i]){
            pushSeed(0,i);
            int columns=flood(1), blocks=0;
            for(int k=0;k<columns;k++)blocks+=hi[queue[k]]-lo[queue[k]]+1;
            if(blocks>largest){largest=blocks;at=i;}
            orphans+=blocks;cells+=columns;groups++;
        }
        samples++;
        if(groups==0)return;
        failures++;floating+=orphans;worst=max(worst,largest);
        System.out.printf("%02d trial=%d seed=%d groups=%d blocks=%d columns=%d biggest=%d x=%d y=%d..%d z=%d%n",
                num,trial,key,groups,orphans,cells,largest,at%n-r,lo[at],hi[at],at/n-r);
    }

    public static void main(String[] args){
        WonderSupports probe=new WonderSupports();
        int extra=args.length==0?0:Integer.parseInt(args[0]);
        for(int trial=0;trial<=extra;trial++){
            if(args.length<=1)for(int i=33;i<=64;i++)probe.test(i,trial);
            else for(int i=1;i<args.length;i++)probe.test(Integer.parseInt(args[i]),trial);
        }
        System.out.printf("tested=%d failed=%d unsupported=%d largest=%d%n",
                probe.samples,probe.failures,probe.floating,probe.worst);
        if(probe.failures>0)throw new AssertionError("unsupported segments");
    }
}
