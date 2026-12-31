package com.yourname.radaraddon.campaign.soldier;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

/** Temporary movement only. Yield to the normal soldier brain on arrival or obstruction. */
final class FrontMarch {
    private static final int LEG_RANGE=16;
    private final List<BlockPos> route;
    private final long until,depart;
    final boolean assault;
    boolean charge;
    private int cursor;
    private long nextPath,progress;
    private int jumps;

    FrontMarch(List<BlockPos> route,boolean assault,long now){
        this.route=route;this.assault=assault;progress=depart=now;
        // A legacy diagonal approach can be over 200 blocks. Give its waypoints
        // time to resolve under shared path budgets, retaining the stall cutoff.
        until=now+(assault?Math.max(380,Math.min(1800,route.size()*55)):Math.max(1200,Math.min(2400,route.size()*75)));
    }
    // Vanilla path construction looks up every chunk in a square with
    // radius FOLLOW_RANGE+8. A soldier's normal range is 64. These 8 m legs
    // need only a 16+8 window; prove it exists before entering vanilla.
    private static boolean ready(ServerLevel l,int x,int z){
        int r=LEG_RANGE+8;
        var chunks=l.getChunkSource();
        for(int u=(x-r)>>4;u<=(x+r)>>4;u++)
            for(int v=(z-r)>>4;v<=(z+r)>>4;v++)if(chunks.getChunkNow(u,v)==null)return false;
        return true;
    }
    boolean step(ServerLevel l,SoldierMob s,long now){
        if(now>=until || s.isPassenger() || assault && now-progress>140)return false;
        if(now<depart){s.getNavigation().stop();return true;}
        while(cursor<route.size()){
            BlockPos pos=route.get(cursor);
            var chunk=l.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            if(chunk==null || !l.isPositionEntityTicking(pos)){
                if(assault)return false;
                s.getNavigation().stop();
                progress=now;
                return true;
            }
            if(charge && s.front!=null){
                charge=false;
                s.front.signalCharge(l,s,now);
            }
            int y=!assault && cursor+1<route.size()
                    ?chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos.getX()&15,pos.getZ()&15)+1
                    :pos.getY();
            double x=pos.getX()+.5,z=pos.getZ()+.5;
            double dx=x-s.getX(),dz=z-s.getZ(),dy=y-s.getY();
            double dist=dx*dx+dz*dz;
            if(dist<1.8 && Math.abs(dy)<(assault?.7:1.15)){cursor++;nextPath=0;progress=now;jumps=0;continue;}
            if(!assault && now-progress>140)return false;
            // A crater, fence or another soldier can make one exact sample
            // unreachable. Let normal navigation attempt the following sample,
            // but never skip the final destination or snap across a collision.
            if(now-progress>60 && cursor+1<route.size()
                    && (assault?route.get(cursor+1).distSqr(s.blockPosition())<=16*16:dist<9*9)){
                cursor++;nextPath=0;progress=now;jumps=0;continue;
            }
            if ((s.horizontalCollision || now-progress>=12) && s.traverse.begin(l,s,now,x,z)) {
                progress=now;
                nextPath=0;
                jumps=0;
                return true;
            }
            // The forward parapet has a raised step. Hop from it over the last slab,
            // respecting collision and gravity. No block edits or position snaps.
            if(dist<3.3 && dy>1 && dy<=2.1 && s.onGround() && now>=nextPath){
                if(++jumps>2)return false;
                s.getNavigation().stop();
                double scale=.17/Math.max(.25,Math.sqrt(dist));
                s.setDeltaMovement(dx*scale,.64,dz*scale);
                nextPath=now+9;
            }else if(assault && dist<3.3 && dy<-.7 && dy>=-3.1 && s.onGround() && now>=nextPath){
                // Vault into verified dry cover. Never teleport, tunnel a wall or loop a blocked jump.
                if(++jumps>2 || !chunk.getFluidState(pos).isEmpty() ||
                        !l.noCollision(s,s.getBoundingBox().move(dx,dy,dz)))return false;
                s.getNavigation().stop();
                double scale=.20/Math.max(.25,Math.sqrt(dist));
                s.setDeltaMovement(dx*scale,.18,dz*scale);
                nextPath=now+11;
            }else if(now>=nextPath && SoldierPathBudget.request(now,s.squad(),s.getId(),false)){
                nextPath=now+16;
                if(!ready(l,s.getBlockX(),s.getBlockZ())){
                    progress=now;
                    return true;
                }
                var nav=s.getNavigation();
                var path=nav.createPath(new BlockPos(pos.getX(),y,pos.getZ()),0,LEG_RANGE);
                if(path!=null)nav.moveTo(path,assault?1.62:1.18);
            }
            return true;
        }
        return false;
    }
}
