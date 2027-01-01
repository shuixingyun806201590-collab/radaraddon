package com.yourname.radaraddon.campaign.soldier;

import java.util.List;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class FrontMarchTest {
    private final Random rng=new Random(13);
    private final SoldierSquad squad=new SoldierSquad(3,-1,-1,0,0);

    private static FrontMarch route(boolean assault,long depart){
        return new FrontMarch(List.of(new BlockPos(6,64,0),new BlockPos(20,64,0)),assault,depart);
    }

    private int tick(FrontMarch march,SoldierBrain brain,int member,long now,long target){
        var s=new SoldierSense();
        s.seen=s.target=target!=0;
        s.targetDist=40;
        s.relayMove=true;
        s.searchPoint=true;
        if(s.seen)squad.sawEnemy(now);
        march.guide(s,brain,squad,member,now,target);
        return brain.step(s,rng).state;
    }

    @Test public void bothRoutesObserveAtTenBlocksAndRespectTheDepartureTime(){
        for(boolean assault:new boolean[]{false,true}){
            var march=route(assault,10);
            var brain=new SoldierBrain(SoldierKind.RIFLE);
            assertTrue(march.checkLook(0,.5,.5));
            assertEquals(SoldierBrain.HOLD,tick(march,brain,0,9,0));
            for(int t=10;t<30;t++){
                double x=.5+(t-10)*.5;
                assertFalse(march.checkLook(t,x,.5));
                assertEquals(SoldierBrain.MOVE,tick(march,brain,0,t,0));
                march.walking(t,x,.5);
            }
            assertTrue(march.checkLook(30,10.5,.5));
            for(int t=30;t<44;t++)assertEquals(SoldierBrain.HOLD,tick(march,brain,0,t,0));
            assertEquals(SoldierBrain.MOVE,tick(march,brain,0,44,0));
            assertFalse(march.arrived(6.5,64,.5));
            assertFalse(march.arrived(20.5,68,.5));
            assertTrue(march.arrived(20.5,64,.5));
        }
    }

    @Test public void slowApproachStillStopsAndLooksAfterFiftyTwoTicks(){
        var march=route(false,0);
        var brain=new SoldierBrain(SoldierKind.RIFLE);
        for(int t=0;t<52;t++){
            assertEquals(t==0,march.checkLook(t,.1*t,0));
            march.walking(t,.1*t,0);
        }
        assertTrue(march.checkLook(52,5.2,0));
        assertEquals(SoldierBrain.HOLD,tick(march,brain,0,52,0));
        assertEquals(SoldierBrain.MOVE,tick(march,brain,0,66,0));
    }

    @Test public void contactStopsBothTeamsThenOnlyOneTeamBounds(){
        for(boolean assault:new boolean[]{false,true}){
            var even=route(assault,0);
            var odd=route(assault,0);
            var first=new SoldierBrain(SoldierKind.RIFLE);
            var second=new SoldierBrain(SoldierKind.RIFLE);
            for(int t=0;t<SoldierBrain.ENGAGE_MIN;t++){
                assertEquals(SoldierBrain.ENGAGE,tick(even,first,2,t,51));
                assertEquals(SoldierBrain.ENGAGE,tick(odd,second,1,t,51));
            }
            assertTrue(first.gun.fired>0 && second.gun.fired>0);
            assertEquals(SoldierBrain.ADVANCE,tick(even,first,2,18,51));
            assertEquals(SoldierBrain.ENGAGE,tick(odd,second,1,18,51));
            assertEquals(SoldierBrain.ENGAGE,tick(even,first,2,19,87));
            assertEquals(SoldierBrain.ADVANCE,tick(odd,second,1,100,51));
            odd.hit(101,null);
            assertEquals(SoldierBrain.ENGAGE,tick(odd,second,1,101,51));
        }
    }

    @Test public void aBlockedRunCannotClaimArrivalOrBypassTheRelay(){
        var march=route(true,0);
        var brain=new SoldierBrain(SoldierKind.RIFLE);
        squad.sawEnemy(0);
        for(int t=0;t<30;t++){
            var s=new SoldierSense();
            s.seen=s.target=s.relayMove=true;
            s.targetDist=40;
            s.mayMove=squad.relay.mayStart(2,false,false,t);
            march.guide(s,brain,squad,2,t,51);
            assertEquals(SoldierBrain.ENGAGE,brain.step(s,rng).state);
        }
        for(int t=30;t<82;t++){
            march.checkLook(t,0,0);
            march.walking(t,0,0);
        }
        brain.state=SoldierBrain.ADVANCE;
        var s=new SoldierSense();
        s.seen=s.target=s.relayMove=true;
        s.targetDist=40;
        assertTrue(march.checkLook(82,0,0));
        march.guide(s,brain,squad,2,82,51);
        assertFalse(s.arrived);
        assertEquals(SoldierBrain.ENGAGE,brain.step(s,rng).state);
    }

    @Test public void nearbyHitPromptsCoverWithoutCreatingATargetAndNoTimeoutLosesTheRoute(){
        var march=route(false,0);
        var brain=new SoldierBrain(SoldierKind.RIFLE);
        var source=new Vec3(15,64,18);
        march.checkLook(0,0,0);
        march.hit(2,source);
        assertTrue(march.checkLook(2,0,0));
        assertSame(source,march.danger(2));
        var s=new SoldierSense();
        s.coverNear=true;
        march.guide(s,brain,squad,2,2,0);
        assertEquals(SoldierBrain.COVER,brain.step(s,rng).state);
        assertFalse(s.target || s.seen || brain.fire);
        assertNull(march.danger(22));
        assertEquals(SoldierBrain.MOVE,tick(march,brain,2,9000,0));
    }

    @Test public void supportHoldsForContactAndResumesOnceContactExpires(){
        var march=route(true,0);
        var support=new SoldierBrain(SoldierKind.LMG);
        squad.sawEnemy(10);
        assertEquals(SoldierBrain.HOLD,tick(march,support,0,60,0));
        assertEquals(SoldierBrain.MOVE,tick(march,support,0,71,0));
    }
}
