package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;

/** Horizontal projection onto the fighting line, independent of terrain residency and altitude. */
final class FrontLayer {
    static final int GROUND=220, LEAVE=350, CAS=650, FLAK=450;
    final FrontSector area;
    final int x,z;
    final double distanceSq;

    private FrontLayer(FrontSector sector,int x,int z,double distanceSq){
        this.area=sector;this.x=x;this.z=z;this.distanceSq=distanceSq;
    }

    // Do not extend activation another 250 metres just because the column's rear pad is there.
    // Clamp the projection to both ends, including the short strip of a diagonal district.
    static FrontLayer project(FrontEdge e,double x,double z,CampaignFronts fronts,double radius){
        if(e.drill() || fronts.stage(e.held())<1 || !(radius>=0))return null;
        var bounds=FrontSector.window(e);
        if(bounds==null)return null;
        int a=e.major((int)Math.floor(x),(int)Math.floor(z)), b=e.minor((int)Math.floor(x),(int)Math.floor(z));
        if(a<e.lo()-radius || a>e.hi()+radius)return null;
        int k=FrontApproach.observedPost(e,a,b);
        var sector=FrontSector.at(e,k);
        if(sector==null || bounds.clamp(k)!=k && !fronts.existing(e,Math.floorDiv(k,32))){
            k=bounds.clamp(k);
            sector=FrontSector.at(e,k);
        }
        return project(sector,k,x,z,radius);
    }

    static FrontLayer project(FrontSector sector,int k,double x,double z,double radius){
        if(sector==null)return null;
        k=sector.clamp(k);
        var edge=sector.edge();
        int side=(edge.alongX()?z:x)<edge.at(k)?-1:1;
        int m=sector.line(k,side),u=edge.x(k,m),v=edge.z(k,m);
        double dx=u+.5-x,dz=v+.5-z,dist=dx*dx+dz*dz;
        return dist<=radius*radius?new FrontLayer(sector,u,v,dist):null;
    }

    /** A lingering player keeps their existing sector, but cannot activate its neighbour at 350. */
    static boolean admits(boolean ground,boolean cas,boolean same,double d2){
        int range=cas?CAS:ground?(same?LEAVE:GROUND):0;
        return range>0 && d2<=range*range;
    }

    static int interval(long key,long now){
        return 600+Math.floorMod(FrontEdge.mix(key^now),601);
    }
}
