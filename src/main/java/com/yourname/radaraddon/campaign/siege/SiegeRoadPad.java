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
    public static boolean onRoad(Integer street,int top){
        return street!=null && top!=Integer.MIN_VALUE && Math.abs((long)top-street)<=1;
    }
    /** A single raised block must not act as a pedestal. Allow a curb, but never a two-block drop. */
    public int floor(SiegeSpotPatch p,int x,int z,Integer street){
        int centre=p.topAt(x,z);
        if(!onRoad(street,centre))return Integer.MIN_VALUE;
        int high=centre,low=centre,level=0;
        for(int dz=-rz;dz<=rz;dz++)for(int dx=-rx;dx<=rx;dx++){
            int y=p.topAt(x+dx,z+dz);
            if(y==Integer.MIN_VALUE)return Integer.MIN_VALUE;
            int i=p.index(x+dx,z+dz);
            if(!p.solid[i] || p.ceil[i]<centre+height)return Integer.MIN_VALUE;
            if(y>high){high=y;level=0;}
            if(y==high)level++;
            low=Math.min(low,y);
            if(high-low>1)return Integer.MIN_VALUE;
        }
        if(level*2<(2*rx+1)*(2*rz+1) || !onRoad(street,high))return Integer.MIN_VALUE;
        if(high>centre)for(int dz=-rz;dz<=rz;dz++)for(int dx=-rx;dx<=rx;dx++)
            if(p.ceil[p.index(x+dx,z+dz)]<high+height)return Integer.MIN_VALUE;
        return high;
    }
}
