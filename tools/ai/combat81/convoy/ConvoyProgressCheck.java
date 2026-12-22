package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.ground.nav.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.campaign.ConvoyProgress.Action.*;

/** Offline; runs real navigation on synthetic pavement, without a live VS hull. */
public final class ConvoyProgressCheck implements GroundTerrain {
    public int version(int x,int z){return 1;}
    public int cellClass(int x,int z){return GroundCell.ROAD;}
    public double height(int x,int z){return 64;}
    public double waterDepth(int x,int z){return 0;}
    static int checks;
    static void check(boolean ok,String msg){checks++;if(!ok)throw new AssertionError(msg);}
    public static void main(String[] args){
        var progress=new ConvoyProgress();
        for(int t=0;t<600;t+=20){
            var action=progress.update(t,t%40==0?100:94,0,true);
            check(action==(t==120||t==280||t==440?BACK_OUT:DRIVE),"oscillation "+t);
        }
        check(progress.update(600,100,.1,true)==CHECK_ROAD,"30s fallback");
        check(progress.update(620,100,.1,true)==DRIVE,"rate limit");
        check(progress.update(760,105,.1,true)==DRIVE,"forward gain");
        check(progress.update(1360,105,4,true)==DRIVE,"moving");
        check(progress.update(1380,105,0,false)==BACK_OUT,"no teleport");
        progress.reset();
        check(progress.update(2080,105,0,true)==DRIVE,"intentional wait");
        check(ConvoyProgress.eligible(-2,80,600,-1,900,-1),"counter");
        check(ConvoyProgress.eligible(5,80,600,202,900,290),"PAC");
        check(!ConvoyProgress.eligible(-1,80,600,-1,900,-1),"test");
        check(!ConvoyProgress.eligible(5,80,600,172,900,-1),"leader");
        check(!ConvoyProgress.eligible(5,80,600,-1,900,315),"hit");
        check(!ConvoyProgress.eligible(5,580,600,-1,900,-1),"end");
        var hull=new AABB(-3,42,-6,3,46,6);
        var center=new Vec3(.1,43.7,1);
        var road=new Vec3(34.5,67,-295.5);
        var pose=ConvoyProgress.pose(road,hull,center);
        check(Math.abs(hull.move(pose.subtract(center)).minY-67.1)<1e-6,"deck alignment");
        check(ConvoyProgress.pose(road,hull.inflate(99),center)==null,"oversize");
        check(ConvoyProgress.pose(road,hull,road)==null,"wrong origin");
        var terrain=new ConvoyProgressCheck();
        var m=GroundModel.TRUCK;
        var map=new GroundNavMap(terrain,new GroundNavRules(m));
        var pilot=new GroundNavPilot(0,m,map,new GroundReservations(4));
        var tank=new GroundNavPilot(1,GroundModel.T72,map,new GroundReservations(4));
        var state=new GroundNavState();state.set(.5,.5,64,0,0,0);
        var b=new GroundNavBudget();
        for(int t=0;t<100;t++){b.beginTick();map.ensureDerivedAround(.5,.5,3,b);}
        check(!pilot.recoverConvoy(.5,44.5),"requires trip");
        tank.trip=new GroundRoadTrip(.5,56.5);
        check(!tank.recoverConvoy(.5,44.5),"tanks unaffected");
        pilot.roadBase=4;pilot.trip=new GroundRoadTrip(.5,56.5);pilot.mode=GroundNavPilot.FAILED;
        pilot.local.blocked=true;pilot.local.staticBlocked=false;
        check(!pilot.recoverConvoy(.5,44.5),"yield");
        pilot.local.staticBlocked=true;
        check(pilot.recoverConvoy(.5,44.5),"blocked retry");
        check(!pilot.recoverConvoy(.5,44.5),"double request");
        int back=0,forward=0;
        var none=new GroundContact[0];
        for(int i=0;i<119;i++){
            b.beginTick();
            pilot.trip.update(pilot,state,i,false);
            var intent=pilot.tick(state,none,0,b);
            if(intent.speed<0 && "escape".equals(intent.why))back++;
            if(back>0 && intent.speed>0)forward++;
        }
        check(back>0 && forward>0,"reverse and resume "+back+"/"+forward);
        check(!pilot.recoverFront(),"truck excluded");
        var tracks=new GroundNavPilot(2,GroundModel.T72,map,new GroundReservations(4));
        check(!tracks.recoverFront(),"idle tank");
        tracks.goTo(.5,44.5);
        for(int i=0;i<50 && tracks.mode!=GroundNavPilot.FOLLOWING;i++){
            b.beginTick();tracks.tick(state,none,0,b);
        }
        check(tracks.recoverFront(),"route stalled");
        check(!tracks.recoverFront(),"one reverse window");
        int backing=0,resumed=0;
        for(int i=0;i<140;i++){
            b.beginTick();
            var intent=tracks.tick(state,none,0,b);
            if(intent.speed<0 && "escape".equals(intent.why))backing++;
            if(backing>0 && intent.speed>0)resumed++;
        }
        check(backing>0 && resumed>0,"tank reverse and resume");
        System.out.println("tank escape "+backing+" forward "+resumed);
        // The front controller samples every 40 ticks, so a blocked pilot can
        // already be FAILED by the time the next watchdog poll arrives.
        var failed=new GroundNavPilot(3,GroundModel.T72,map,new GroundReservations(4));
        failed.goTo(.5,44.5);
        for(int i=0;i<50 && failed.mode!=GroundNavPilot.FOLLOWING;i++){
            b.beginTick();failed.tick(state,none,0,b);
        }
        check(failed.mode==GroundNavPilot.FOLLOWING,"test needs a real route");
        failed.mode=GroundNavPilot.FAILED;
        failed.local.blocked=true;
        failed.local.staticBlocked=true;
        check(!failed.recoverFront(),"reject an unrelated failure");
        // Simulate the static rejection limit at the first blocked decision.
        failed.blockedReplanLimit=0;
        failed.local.staticBlocked=false;
        check(!failed.recoverFront(),"yield before recovery");
        failed.local.staticBlocked=true;
        check(failed.recoverFront(),"blocked route resumes");
        check(!failed.recoverFront(),"no duplicate recovery");
        failed.blockedReplanLimit=4;
        int reverse=0,forwardAgain=0;
        for(int i=0;i<140;i++){
            b.beginTick();
            var intent=failed.tick(state,none,0,b);
            if(intent.speed<0 && "escape".equals(intent.why))reverse++;
            if(reverse>0 && intent.speed>0)forwardAgain++;
        }
        check(reverse>0 && forwardAgain>0,"recover after blocked limit");
        System.out.println("PASS convoy progress "+checks+" checks, escape "+back+", forward "+forward);
    }
}
