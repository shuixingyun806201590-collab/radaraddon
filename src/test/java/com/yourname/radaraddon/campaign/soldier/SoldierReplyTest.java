package com.yourname.radaraddon.campaign.soldier;

import java.util.Random;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public class SoldierReplyTest {
    private final Random random=new Random(61);

    private static SoldierSense enemy(double distance){
        SoldierSense s=new SoldierSense();
        s.target=s.seen=true;
        s.targetDist=distance;
        return s;
    }

    @After public void clearBudget(){SoldierPathBudget.clear();}

    @Test public void exposedSoldiersReplyBeforeTakingCoverAndDoNotWaitOnABlockedShot(){
        for(boolean hurt:new boolean[]{false,true}){
            var brain=new SoldierBrain(SoldierKind.RIFLE);
            var s=enemy(48);
            s.coverNear=true;
            s.hurt=hurt;
            s.proactive=!hurt;
            s.stoppedTicks=0;
            for(int t=0;t<18 && brain.state!=SoldierBrain.COVER;t++){
                brain.step(s,random);
                if(brain.fire)assertTrue(brain.movingFire && brain.state==SoldierBrain.ENGAGE);
            }
            assertEquals(2,brain.gun.fired);
            assertEquals(SoldierBrain.GO_COVER,brain.go);
            assertEquals(SoldierKind.MAGAZINE[brain.kind]-2,brain.gun.rounds);
        }
        var blocked=new SoldierBrain(SoldierKind.RIFLE);
        var s=enemy(29);
        s.hurt=s.coverNear=true;
        s.shotRay=()->false;
        for(int i=0;i<=SoldierBrain.REPLY_TICKS;i++)blocked.step(s,random);
        assertEquals(SoldierBrain.COVER,blocked.state);
        assertEquals(0,blocked.gun.fired);
        assertEquals(SoldierKind.MAGAZINE[0],blocked.gun.rounds);
    }

    @Test public void coversAndBothRetreatMovesKeepWalkingWhileReturningShortBursts(){
        for(int state:new int[]{SoldierBrain.COVER,SoldierBrain.ADVANCE,SoldierBrain.MOVE}){
            var b=new SoldierBrain(SoldierKind.LMG);
            var s=enemy(55);
            s.moving=true;
            s.stoppedTicks=0;
            if(state==SoldierBrain.COVER)s.coverNear=s.hurt=s.committedCover=true;
            else {
                s.retreating=s.fallback=s.goal=true;
                if(state==SoldierBrain.ADVANCE)s.tacticPoint=s.relayMove=true;
                else s.breakContact=true;
            }
            for(int i=0;i<17;i++){
                b.step(s,random);
                assertEquals(state,b.state);
                assertTrue(b.go!=SoldierBrain.GO_NONE);
                if(b.fire)assertTrue(b.movingFire && b.aiming && !b.suppress);
            }
            assertEquals(2,b.gun.fired);
            assertEquals(0,b.gun.burstLeft);
            assertEquals(2*SoldierShot.sigma(b.kind,false,55,16),SoldierShot.sigma(b.kind,true,55,16),0);
        }
    }

    @Test public void visibleCoverHasShortLimitButBlindUpstairsMoveKeepsItsPath(){
        var b=new SoldierBrain(SoldierKind.RIFLE);
        var s=enemy(60);
        s.proactive=s.coverNear=s.floorMove=true;
        b.step(s,random);
        s.proactive=false;
        s.committedCover=true;
        for(int i=1;i<SoldierBrain.VISIBLE_COVER_RUN;i++)assertEquals(SoldierBrain.COVER,b.step(s,random).state);
        assertEquals(SoldierBrain.ENGAGE,b.step(s,random).state);
        var blind=new SoldierBrain(SoldierKind.RIFLE);
        s.target=s.seen=false;
        s.proactive=true;
        blind.step(s,random);
        s.proactive=false;
        for(int i=0;i<90;i++)assertEquals(SoldierBrain.COVER,blind.step(s,random).state);
        assertEquals(0,blind.gun.fired);
        assertTrue(SoldierBrain.EXPOSED_MIN>20);
    }

    @Test public void movingEngageRequiresAHurtVisibleTargetInRange(){
        for(int code=0;code<4;code++){
            var b=new SoldierBrain(SoldierKind.RIFLE);
            var s=enemy(code==1?49:30);
            s.hurt=code!=2;
            s.seen=code!=3;
            s.stoppedTicks=0;
            for(int i=0;i<16;i++)b.step(s,random);
            assertEquals(code==0?2:0,b.gun.fired);
            if(code!=0)assertEquals("stoppedTicks",b.noFireReason(s));
        }
    }

    @Test public void aHitPeekAnswersOnceThenWithdrawsEvenIfRaysAreUnavailable(){
        for(boolean clear:new boolean[]{false,true}){
            var b=new SoldierBrain(SoldierKind.RIFLE);
            var s=enemy(22);
            b.state=SoldierBrain.PEEK;
            b.cycle=true;
            b.peekBurst=3;
            s.newHit=true;
            s.shotRay=()->clear;
            b.gun.raised=SoldierKind.RAISE;
            for(int i=0;i<12 && b.state==SoldierBrain.PEEK;i++){
                b.step(s,random);
                s.newHit=false;
            }
            assertEquals(SoldierBrain.RETURN,b.state);
            assertEquals(clear?1:0,b.gun.fired);
        }
    }

    @Test public void closeContactInterruptsCoverWithoutBypassingReloadSafetyOrFriendlyChecks(){
        for(int mode=0;mode<5;mode++){
            var b=new SoldierBrain(SoldierKind.RIFLE);
            b.state=SoldierBrain.COVER;
            var s=enemy(12);
            s.closeContact=s.committedCover=s.coverNear=s.proactive=true;
            s.stoppedTicks=0;
            s.friendlyInLine=mode==1;
            s.throwing=mode==2;
            if(mode==3)b.gun.reload();
            boolean denied=mode==4;
            s.shotRay=()->!denied;
            for(int i=0;i<3;i++)b.step(s,random);
            if(mode==0){
                assertEquals(SoldierBrain.ENGAGE,b.state);
                assertTrue(b.fire && b.movingFire);
            }else assertEquals(0,b.gun.fired);
            if(mode==1)assertEquals("friendlyInLine",b.noFireReason(s));
            if(mode==4)assertEquals("rayBudget",b.noFireReason(s));
        }
    }

    @Test public void launchersNeverUseMovingRifleFire(){
        for(int kind:new int[]{SoldierKind.RPG,SoldierKind.VERBA}){
            var b=new SoldierBrain(kind);
            var s=enemy(10);
            s.closeContact=s.retreating=s.breakContact=s.goal=true;
            s.stoppedTicks=0;
            for(int i=0;i<40;i++)b.step(s,random);
            assertEquals(0,b.gun.fired);
        }
    }

    @Test public void closeLookAndShotReservesAreIndependentAndBounded(){
        SoldierPathBudget.clear();
        assertTrue(SoldierPathBudget.ray(1,SoldierPathBudget.RAYS_PER_TICK));
        for(boolean shot:new boolean[]{false,true}){
            assertTrue(SoldierPathBudget.closeRay(1,SoldierPathBudget.CLOSE_RAYS,shot));
            assertFalse(SoldierPathBudget.closeRay(1,1,shot));
            assertFalse(SoldierPathBudget.ray(1,1));
        }
        assertEquals(SoldierPathBudget.RAYS_PER_TICK+2*SoldierPathBudget.CLOSE_RAYS,SoldierPathBudget.rays(1));
        assertTrue(SoldierPathBudget.closeRay(2,2,true));
        assertEquals(2,SoldierPathBudget.rays(2));
        assertFalse(SoldierPathBudget.ray(2,SoldierPathBudget.RAYS_PER_TICK));
    }
}
