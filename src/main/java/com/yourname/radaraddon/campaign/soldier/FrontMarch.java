package com.yourname.radaraddon.campaign.soldier;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** The trench route supplies the brain's next MOVE or ADVANCE, never a separate combat order. */
final class FrontMarch {
    private static final int LEG_RANGE=16;
    private static final int STRIDE=10, STRIDE_TICKS=52, OBSERVE=14;
    private final List<BlockPos> route;
    private final long depart;
    final boolean assault;
    boolean charge;
    private int cursor;
    private long nextPath, lastStep=-2, pauseUntil, contact, hitUntil, finishedAt=-1;
    private int jumps, attempts, walking;
    private double fromX,fromZ;
    private Vec3 incoming;
    private boolean look=true;

    FrontMarch(List<BlockPos> route,boolean assault,long now){
        this.route=route;this.assault=assault;depart=now;
    }

    void hit(long now,Vec3 source){
        // A hit gives a direction for cover, never a target or a firing solution.
        incoming=source;
        hitUntil=now+SoldierBrain.AIM_HOLD;
        look=true;
    }
    Vec3 danger(long now){return now<hitUntil?incoming:null;}

    boolean checkLook(long now,double x,double z){
        if(lastStep!=now-1)walking=0;
        double dx=x-fromX,dz=z-fromZ;
        double moved=dx*dx+dz*dz;
        if(walking>0 && (walking>=STRIDE_TICKS || moved>=STRIDE*STRIDE)){
            walking=0;
            // A blocked path still needs a look, but cannot complete a relay handoff.
            if(moved>=4)finishedAt=now;
            pauseUntil=now+OBSERVE;
            look=true;
        }
        boolean due=look;
        look=false;
        return due;
    }

    void guide(SoldierSense sense,SoldierBrain brain,SoldierSquad squad,int member,long now,long target){
        // A new contact breaks even a committed bound. Refreshes of the same
        // contact leave time for the brain's return burst and the next bound.
        if(target!=0 && target!=contact)pauseUntil=Math.max(pauseUntil,now+SoldierBrain.ENGAGE_MIN);
        contact=target;
        boolean advance=now>=depart && now>=pauseUntil && now>=hitUntil && !sense.hurt && !sense.newHit && !sense.supporting
                && (!sense.seen || sense.targetDist>12)
                && (squad==null || squad.mayMove(member,brain.kind==SoldierKind.LMG,now));
        // Hold the assigned route while observing. A hunt, patrol or a direct
        // path to the home post would otherwise bypass the next waypoint.
        sense.goal=true;
        sense.atGoal=!advance;
        sense.push=advance;
        sense.noPatrol=sense.atPatrol=true;
        sense.searchPoint=false;
        sense.mayMove&=advance;
        sense.tacticPoint=advance && (brain.state==SoldierBrain.ADVANCE || sense.seen);
        if(brain.state==SoldierBrain.ADVANCE)sense.arrived=now==finishedAt;
        if(now<hitUntil && sense.coverNear && !sense.inCover && !sense.arrived)sense.proactive=true;
    }

    boolean arrived(double x,double y,double z){
        if(route.isEmpty())return true;
        var end=route.get(route.size()-1);
        double dx=end.getX()+.5-x,dz=end.getZ()+.5-z;
        return dx*dx+dz*dz<1.8 && Math.abs(end.getY()-y)<(assault?.7:1.15);
    }
    void walking(long now,double x,double z){
        if(lastStep!=now-1)nextPath=0;
        if(walking++==0){fromX=x;fromZ=z;}
        lastStep=now;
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
    void step(ServerLevel l,SoldierMob s,long now,double near){
        if(lastStep!=now-1)s.getNavigation().stop();
        walking(now,s.getX(),s.getZ());
        while(cursor<route.size()){
            BlockPos pos=route.get(cursor);
            var chunk=l.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            if(chunk==null || !l.isPositionEntityTicking(pos)){
                s.getNavigation().stop();
                return;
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
            if(dist<1.8 && Math.abs(dy)<(assault?.7:1.15)){cursor++;nextPath=0;attempts=jumps=0;continue;}
            // Combat, observation and waiting for chunks do not age a blocked leg.
            attempts++;
            // A crater, fence or another soldier can make one exact sample
            // unreachable. Let normal navigation attempt the following sample,
            // but never skip the final destination or snap across a collision.
            if(attempts>60 && cursor+1<route.size()
                    && (assault?route.get(cursor+1).distSqr(s.blockPosition())<=16*16:dist<9*9)){
                cursor++;nextPath=0;attempts=jumps=0;continue;
            }
            if ((s.horizontalCollision || attempts>=12) && s.traverse.begin(l,s,now,x,z)) {
                attempts=0;
                nextPath=0;
                jumps=0;
                return;
            }
            // The forward parapet has a raised step. Hop from it over the last slab,
            // respecting collision and gravity. No block edits or position snaps.
            if(jumps<2 && dist<3.3 && dy>1 && dy<=2.1 && s.onGround() && now>=nextPath){
                jumps++;
                s.getNavigation().stop();
                double scale=.17/Math.max(.25,Math.sqrt(dist));
                s.setDeltaMovement(dx*scale,.64,dz*scale);
                nextPath=now+9;
            }else if(jumps<2 && assault && dist<3.3 && dy<-.7 && dy>=-3.1 && s.onGround() && now>=nextPath
                    && chunk.getFluidState(pos).isEmpty() && l.noCollision(s,s.getBoundingBox().move(dx,dy,dz))){
                // Vault into verified dry cover. Never teleport, tunnel a wall or loop a blocked jump.
                jumps++;
                s.getNavigation().stop();
                double scale=.20/Math.max(.25,Math.sqrt(dist));
                s.setDeltaMovement(dx*scale,.18,dz*scale);
                nextPath=now+11;
            }else if(now>=nextPath && SoldierPathBudget.request(now,s.squad(),s.getId(),false,near)){
                nextPath=now+16;
                if(!ready(l,s.getBlockX(),s.getBlockZ())){
                    s.getNavigation().stop();
                    return;
                }
                var nav=s.getNavigation();
                var path=nav.createPath(new BlockPos(pos.getX(),y,pos.getZ()),0,LEG_RANGE);
                if(path!=null)nav.moveTo(path,assault?1.62:1.18);
            }
            return;
        }
    }
}
