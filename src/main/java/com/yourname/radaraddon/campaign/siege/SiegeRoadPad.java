package com.yourname.radaraddon.campaign.siege;

/** Deployment in blueprint orientation. Heights here are the Y of pavement blocks, not their top faces. */
public final class SiegeRoadPad {
    public final int rx,rz,height;
    public SiegeRoadPad(int width,int depth,int high,int anchorX,int anchorZ){
        // Include both the blueprint anchor and the geometric centre, plus an empty border.
        rx=Math.max(anchorX,width-1-anchorX)+1;
        rz=Math.max(anchorZ,depth-1-anchorZ)+1;
        height=high+2;
    }
    public int reach(){return Math.max(rx,rz);}
    /** Recheck the whole reserved rectangle. A seed can be in enemy territory
     * even when the nearest level road crosses a captured sector. */
    public boolean defended(SiegeTankTown town,int x,int z){
        for(int dz=-rz;dz<=rz;dz++)for(int dx=-rx;dx<=rx;dx++){
            int sector=town.sectors.at(x+dx,z+dz);
            if(sector<0 || sector>=town.holder.length || town.holder[sector]!=SiegeCapture.FOE)return false;
        }
        return true;
    }
    public boolean rearClear(SiegeTankTown town,int x,int z){
        if(!SiegeSpotCheck.rear(town,x,z))return false;
        var base=town.sectors.layout.friendly;
        if(Math.hypot(x-base.x,z-base.z)<=SiegeLayout.BASE_RADIUS+Math.hypot(rx,rz))return false;
        for(int i=0;i<town.count();i++){
            var point=town.sectors.zones.get(i);
            int dx=Math.max(0,Math.abs(x-point.x)-rx),dz=Math.max(0,Math.abs(z-point.z)-rz);
            if(dx*dx+dz*dz<=town.sectors.radius[i]*town.sectors.radius[i])return false;
        }
        return true;
    }

    public static boolean onRoad(Integer street,int top){
        return street!=null && top!=Integer.MIN_VALUE && Math.abs((long)top-street)<=1;
    }
    /** A single raised block must not act as a pedestal. Allow a curb, but never a two-block drop. */
    public int floor(SiegeSpotPatch p,int x,int z,Integer street){
        return floor(p,x,z,street,1,null);
    }

    private static int reject(int[] counts,int reason){
        if(counts!=null)counts[reason]++;
        return Integer.MIN_VALUE;
    }

    public int floor(SiegeSpotPatch p,int x,int z,Integer street,int relief,int[] counts){
        int centre=p.topAt(x,z);
        if(centre==Integer.MIN_VALUE)return reject(counts,SiegeSpotCheck.UNLOADED);
        if(!onRoad(street,centre))return reject(counts,SiegeSpotCheck.OFF_LEVEL);
        int high=centre,low=centre,level=0,ceiling=Integer.MAX_VALUE;
        for(int dz=-rz;dz<=rz;dz++)for(int dx=-rx;dx<=rx;dx++){
            int y=p.topAt(x+dx,z+dz);
            if(y==Integer.MIN_VALUE)return reject(counts,SiegeSpotCheck.UNLOADED);
            int i=p.index(x+dx,z+dz);
            if(!p.solid[i])return reject(counts,SiegeSpotCheck.ROOF);
            ceiling=Math.min(ceiling,p.ceil[i]);
            if(ceiling<centre+height)return reject(counts,SiegeSpotCheck.COVERED);
            if(y>high){high=y;level=0;}
            if(y==high)level++;
            low=Math.min(low,y);
            if(high-low>relief)return reject(counts,SiegeSpotCheck.UNEVEN);
        }
        if(relief==1 && !onRoad(street,high))return reject(counts,SiegeSpotCheck.OFF_LEVEL);
        if(relief==1 && level*2<(2*rx+1)*(2*rz+1))return reject(counts,SiegeSpotCheck.UNEVEN);
        if(ceiling<high+height)return reject(counts,SiegeSpotCheck.COVERED);
        return high;
    }
}
