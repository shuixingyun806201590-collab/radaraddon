package com.yourname.radaraddon.ai.tac;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class HeliGroundAttackTest {
    @Test public void crewHasFirstGroundPriorityAcrossLoadouts(){
        for(boolean rockets:new boolean[]{false,true})for(boolean guided:new boolean[]{false,true}){
            int crew=HeliRules.rank(false,false,false,false,false,guided,rockets,true);
            assertTrue(crew<HeliRules.rank(false,true,true,true,false,guided,rockets));
            assertTrue(crew<HeliRules.rank(false,false,true,false,false,guided,rockets));
            assertTrue(crew<HeliRules.rank(false,false,false,false,false,guided,rockets));
        }
    }

    @Test public void narrowOpticalGapDoesNotClearTheLaunchCorridor(){
        Vec3 from=new Vec3(.5,3.5,.5),to=new Vec3(.5,3.5,200.5);
        assertTrue(HeliWeapons.endsClear(from,to,p->false));
        for(BlockPos obstruction:new BlockPos[]{new BlockPos(0,3,7),new BlockPos(-1,3,22),
                new BlockPos(1,3,179),new BlockPos(0,3,198),new BlockPos(0,8,200)})
            assertFalse(obstruction.toString(),HeliWeapons.endsClear(from,to,obstruction::equals));
        assertTrue(HeliWeapons.endsClear(from,to,p->p.getY()<3));
    }

    @Test public void blockedAtCloseRangePopsThenShiftsInsteadOfFiring(){
        var p=new HeliPicture();
        p.pos=new TacV(0,60,0);
        p.tpos=new TacV(0,1,360);
        p.hasTarget=p.landTarget=true;
        p.kind=HeliPlanner.KIND_AGM;p.agm=2;p.los=false;
        var m=new HeliMemory();
        for(int tick=0;tick<300;tick++){
            p.t=tick/20.;
            var c=HeliPlanner.plan(p,m);
            assertFalse(c.fireAgm);
            if(p.t<=HeliPlanner.POP_TIME){
                assertEquals(HeliMode.POPUP,c.mode);
                assertTrue(c.vel.y>0);
            }else{
                assertEquals(HeliMode.MASK,c.mode);
                assertTrue(Math.abs(c.vel.x)>0);
            }
        }
    }
}
