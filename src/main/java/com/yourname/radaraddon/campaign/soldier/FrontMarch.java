package com.yourname.radaraddon.campaign.soldier;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Temporary movement only. Yield to the normal soldier brain on arrival or obstruction. */
final class FrontMarch {
    private final List<BlockPos> route;
    private final long until,depart;
    final boolean assault;
    private int cursor;
    private long nextPath,progress;

    FrontMarch(List<BlockPos> route,boolean assault,long now){
        this.route=route;this.assault=assault;progress=depart=now;
        // A legacy diagonal approach can be over 200 blocks. Give its waypoints
        // time to resolve under shared path budgets, retaining the stall cutoff.
        until=now+(assault?Math.max(380,Math.min(1800,route.size()*55)):Math.max(1200,Math.min(2400,route.size()*75)));
    }
    boolean step(ServerLevel l,SoldierMob s,long now){
        if(now>=until || now-progress>140 || s.isPassenger())return false;
        if(now<depart){s.getNavigation().stop();return true;}
        while(cursor<route.size()){
            BlockPos pos=route.get(cursor);
            double x=pos.getX()+.5,z=pos.getZ()+.5;
            double dx=x-s.getX(),dz=z-s.getZ(),dy=pos.getY()-s.getY();
            double dist=dx*dx+dz*dz;
            if(dist<1.8 && Math.abs(dy)<(assault?.7:1.15)){cursor++;nextPath=0;progress=now;continue;}
            if(l.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null)return false;
            // A crater, fence or another soldier can make one exact sample
            // unreachable. Let normal navigation attempt the following sample,
            // but never skip the final destination or snap across a collision.
            if(assault && now-progress>60 && cursor+1<route.size()
                    && route.get(cursor+1).distSqr(s.blockPosition())<=16*16){
                cursor++;nextPath=0;progress=now;continue;
            }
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
