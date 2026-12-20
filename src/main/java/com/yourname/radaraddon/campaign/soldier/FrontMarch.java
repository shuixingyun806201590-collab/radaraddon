package com.yourname.radaraddon.campaign.soldier;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Temporary movement only. Yield to the normal soldier brain on arrival or obstruction. */
final class FrontMarch {
    private final List<BlockPos> route;
    private final long until;
    final boolean assault;
    private int cursor;
    private long nextPath,progress;

    FrontMarch(List<BlockPos> route,boolean assault,long now){
        this.route=route;this.assault=assault;progress=now;until=now+(assault?380:Math.max(1200,Math.min(2400,route.size()*75)));
    }
    boolean step(ServerLevel l,SoldierMob s,long now){
        if(now>=until || now-progress>140 || s.isPassenger())return false;
        while(cursor<route.size()){
            BlockPos pos=route.get(cursor);
            double x=pos.getX()+.5,z=pos.getZ()+.5;
            double dx=x-s.getX(),dz=z-s.getZ(),dy=pos.getY()-s.getY();
            double dist=dx*dx+dz*dz;
            if(dist<1.8 && Math.abs(dy)<(assault?.7:1.15)){cursor++;nextPath=0;progress=now;continue;}
            if(l.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null)return false;
            // The forward parapet has a raised step. Hop from it over the last slab,
            // respecting collision and gravity. No block edits or position snaps.
            if(assault && dist<3.3 && dy>1 && dy<=2.1 && s.onGround()){
                s.getNavigation().stop();
                double scale=.17/Math.max(.25,Math.sqrt(dist));
                s.setDeltaMovement(dx*scale,.64,dz*scale);
                nextPath=now+9;
            }else if(now>=nextPath && SoldierPathBudget.request(now,s.squad(),s.getId(),false)){
                nextPath=now+16;
                s.getNavigation().moveTo(x,pos.getY(),z,assault?1.24:1.05);
            }
            return true;
        }
        return false;
    }
}
